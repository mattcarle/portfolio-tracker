import { Fragment, useEffect, useMemo, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { api, type Currency, type Holding, type HoldingTotals } from '../api';
import { localeDate } from '../dates';
import DatePicker from '../components/DatePicker';
import HoldingsGraph from '../components/HoldingsGraph';
import HoldingFilterTree, { type HoldingChoice } from '../components/HoldingFilterTree';
import { ChartIcon, TableIcon } from '../components/icons';
import { FormError, MessageDialog } from '../components/ui';
import { usePortfolios } from '../PortfolioContext';

/** Today's date in the browser's time zone, as yyyy-mm-dd. */
function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

/** The given date (yyyy-mm-dd) if it is a working day, otherwise the Friday before it. */
function latestWorkingDay(date: string): string {
  let d = date;
  for (;;) {
    const [y, m, day] = d.split('-').map(Number);
    const weekday = new Date(y, m - 1, day).getDay();
    if (weekday !== 0 && weekday !== 6) return d;
    d = addDays(d, -1);
  }
}

/** The date a given period before another (yyyy-mm-dd): a day is the previous working day; a month is the same day of the month (the last day if there is none). */
type Period = '1D' | '1W' | '1M' | '3M' | '6M' | '1Y';
const PERIODS: [Period, string][] = [
  ['1D', 'the previous working day'], ['1W', '1 week earlier'], ['1M', '1 month earlier'],
  ['3M', '3 months earlier'], ['6M', '6 months earlier'], ['1Y', '1 year earlier'],
];
function minusPeriod(date: string, period: Period): string {
  if (period === '1D') return previousWorkingDay(date);
  if (period === '1W') return addDays(date, -7);
  const months = period === '1M' ? 1 : period === '3M' ? 3 : period === '6M' ? 6 : 12;
  const [y, m, d] = date.split('-').map(Number);
  const lastDay = new Date(y, m - 1 - months + 1, 0).getDate();   // the last day of the month it lands in
  return new Date(y, m - 1 - months, Math.min(d, lastDay)).toLocaleDateString('sv-SE');
}

/** The working day (Monday to Friday; holidays are not known) before the given date (yyyy-mm-dd). */
function previousWorkingDay(date: string): string {
  let d = addDays(date, -1);
  for (;;) {
    const [y, m, day] = d.split('-').map(Number);
    const weekday = new Date(y, m - 1, day).getDay();
    if (weekday !== 0 && weekday !== 6) return d;
    d = addDays(d, -1);
  }
}

/** The working day (Monday to Friday) after the given date (yyyy-mm-dd). */
function nextWorkingDay(date: string): string {
  let d = addDays(date, 1);
  for (;;) {
    const [y, m, day] = d.split('-').map(Number);
    const weekday = new Date(y, m - 1, day).getDay();
    if (weekday !== 0 && weekday !== 6) return d;
    d = addDays(d, 1);
  }
}

/** The number of working days from one date (yyyy-mm-dd) to a later one: Fri 4 Dec to Mon 7 Dec is 1. */
function workingDaysBetween(from: string, to: string): number {
  let count = 0;
  for (let d = from; d < to; d = nextWorkingDay(d)) count++;
  return count;
}

/** The date the given number of working days before a date (yyyy-mm-dd). */
function minusWorkingDays(date: string, days: number): string {
  let d = date;
  for (let i = 0; i < days; i++) d = previousWorkingDay(d);
  return d;
}

/** The date (yyyy-mm-dd) a number of days before or after the given one. */
function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d + days).toLocaleDateString('sv-SE');
}

function RefreshIcon() {
  return (
    <svg className="refresh-icon" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2"
         strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M21 12a9 9 0 1 1-2.64-6.36" />
      <path d="M21 3v6h-6" />
    </svg>
  );
}

/** Whether the browser window matches a media query; follows changes (rotating a phone, resizing). */
function useMediaQuery(query: string): boolean {
  const [matches, setMatches] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const list = window.matchMedia(query);
    const onChange = () => setMatches(list.matches);
    onChange();
    list.addEventListener('change', onChange);
    return () => list.removeEventListener('change', onChange);
  }, [query]);
  return matches;
}

/** Below this width the holdings are shown as cards rather than as a table. */
const MOBILE_QUERY = '(max-width: 700px)';

function Chevron({ direction }: { direction: 'left' | 'right' }) {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5"
         strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={direction === 'left' ? 'M15 18l-6-6 6-6' : 'M9 18l6-6-6-6'} />
    </svg>
  );
}

// ---- rows -------------------------------------------------------------------------------------------------------

/** One security in one portfolio (the selected one or a sub-portfolio), in one currency. */
interface Row {
  key: string;
  securityId: number;
  name: string;
  portfolioId: number;
  portfolioName: string;
  currency: string; // '' if the security has none
  quantity: number;
  price: number | null;
  priceDate: string | null;
  priceSource: string | null;
  priceAsOf: string | null;
  marketValue: number | null;
  bookValue: number | null;
  /** change in value since the previous price; null if there is none */
  dayGain: number | null;
  /** value at the previous price, which the day gain is a percentage of */
  dayBase: number | null;
}

function toRows(holdings: Holding[]): Row[] {
  const byKey = new Map<string, Row>();
  for (const h of holdings) {
    const dayBase = h.previousPrice === null ? null : h.quantity * h.previousPrice;
    const key = `${h.portfolioId}:${h.securityId}`;
    const row = byKey.get(key);
    if (!row) {
      byKey.set(key, {
        key, securityId: h.securityId, name: h.securityName, portfolioId: h.portfolioId, portfolioName: h.portfolioName, currency: h.currency ?? '', quantity: h.quantity,
        price: h.price, priceDate: h.priceDate, priceSource: h.priceSource, priceAsOf: h.priceAsOf, marketValue: h.marketValue, bookValue: h.bookValue,
        dayGain: h.dayGain, dayBase,
      });
      continue;
    }
    // the same security twice in one portfolio: add up (a figure is only known if it is known in both)
    row.quantity += h.quantity;
    row.marketValue = row.marketValue === null || h.marketValue === null ? null : row.marketValue + h.marketValue;
    row.bookValue = row.bookValue === null || h.bookValue === null ? null : row.bookValue + h.bookValue;
    row.dayGain = row.dayGain === null || h.dayGain === null ? null : row.dayGain + h.dayGain;
    row.dayBase = row.dayBase === null || dayBase === null ? null : row.dayBase + dayBase;
  }
  return [...byKey.values()];
}

/** An amount of gain and what it is a percentage of. */
interface Gain {
  amount: number;
  base: number | null;
}

function totalGain(r: Row): Gain | null {
  return r.marketValue === null || r.bookValue === null ? null : { amount: r.marketValue - r.bookValue, base: r.bookValue };
}

function dayGain(r: Row): Gain | null {
  return r.dayGain === null ? null : { amount: r.dayGain, base: r.dayBase };
}

/** The average price paid: the book value over the quantity; null if either is unknown or there is no quantity. */
function averagePrice(r: Row): number | null {
  return r.bookValue === null || r.quantity === 0 ? null : r.bookValue / r.quantity;
}

/** The sum of the gains that are known, or null if none is. */
function sumGains(gains: (Gain | null)[]): Gain | null {
  const known = gains.filter((g): g is Gain => g !== null);
  if (known.length === 0) return null;
  const withBase = known.filter((g) => g.base !== null);
  return {
    amount: known.reduce((n, g) => n + g.amount, 0),
    base: withBase.length === 0 ? null : withBase.reduce((n, g) => n + (g.base as number), 0),
  };
}

function sumKnown(values: (number | null)[]): number | null {
  const known = values.filter((v): v is number => v !== null);
  return known.length === 0 ? null : known.reduce((n, v) => n + v, 0);
}

// ---- formatting -------------------------------------------------------------------------------------------------

function plain(n: number | null, digits: number): string {
  return n === null ? '—' : n.toLocaleString(undefined, { minimumFractionDigits: digits, maximumFractionDigits: digits });
}

function signed(n: number, digits: number): string {
  return n.toLocaleString(undefined, {
    minimumFractionDigits: digits, maximumFractionDigits: digits, signDisplay: 'exceptZero',
  });
}

function qty(n: number): string {
  return n.toLocaleString(undefined, { maximumFractionDigits: 3 });
}

const CURRENCY_SYMBOLS: Record<string, string> = { USD: '$', GBP: '£', EUR: '€', JPY: '¥' };

/**
 * An amount, already formatted as text, with its currency: the symbol in front for USD, GBP, EUR and JPY (after any sign),
 * otherwise the ISO code in small text after it. Text that is not an amount ('—') is left as it is.
 */
function money(text: string, code: string): ReactNode {
  if (!/\d/.test(text) || !code) return text;
  const symbol = CURRENCY_SYMBOLS[code];
  if (symbol === undefined) return <>{text}<small className="ccy"> {code}</small></>;
  const sign = /^[-+\u2212]/.test(text) ? text[0] : '';
  return `${sign}${symbol}${text.slice(sign.length)}`;
}

/**
 * What one unit of the reference currency buys in another, e.g. "£1 = $1.321" or "£1 = 1.85 CAD" (null when the
 * currency is the reference currency itself or has no rate). {@code rate} is the value of one unit of the currency
 * in the reference currency.
 */
function exchangeRateText(code: string, reference: string, rate: number | null): string | null {
  if (code === reference || rate === null || rate <= 0) return null;
  const amount = (1 / rate).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 4 });
  const from = CURRENCY_SYMBOLS[reference] !== undefined ? `${CURRENCY_SYMBOLS[reference]}1` : `1 ${reference}`;
  const to = CURRENCY_SYMBOLS[code] !== undefined ? `${CURRENCY_SYMBOLS[code]}${amount}` : `${amount} ${code}`;
  return `${from} = ${to}`;
}

/** The name of a price source as shown to the user. */
/** The tooltip of a price: where it came from and, if the source said, the time it is as of. */
function priceTitle(r: Row): string | undefined {
  if (!r.priceSource) return undefined;
  // the time if the source gave one, otherwise just the day the price is for
  const asOf = r.priceAsOf
    ? `, as of ${new Date(r.priceAsOf).toLocaleString('en-GB', { dateStyle: 'medium', timeStyle: 'short' })}`
    : r.priceDate
      ? `, as of ${new Date(`${r.priceDate}T00:00:00`).toLocaleDateString('en-GB', { dateStyle: 'medium' })}`
      : '';
  return `Source: ${sourceName(r.priceSource)}${asOf}`;
}

/** Where a price is from and when: "Price as of 12 Dec 2026, 16:30 (Yahoo)" (just the date if the source gave no time). */
function priceFromText(r: Row): string {
  if (!r.priceSource || !r.priceDate) return 'no price';
  const when = r.priceAsOf
    ? new Date(r.priceAsOf).toLocaleString('en-GB', { dateStyle: 'medium', timeStyle: 'short' })
    : new Date(`${r.priceDate}T00:00:00`).toLocaleDateString('en-GB', { dateStyle: 'medium' });
  return `Price as of ${when} (${sourceName(r.priceSource)})`;
}

function sourceName(source: string): string {
  return source === 'YAHOO' ? 'Yahoo' : source === 'FT' ? 'FT' : source;
}

function priceText(n: number | null): string {
  return n === null ? '—' : n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 4 });
}

/** A gain as a percentage of what it is a gain on; null if that is unknown or zero. */
function gainPct(gain: Gain | null): number | null {
  return gain === null || gain.base === null || gain.base === 0 ? null : (gain.amount / gain.base) * 100;
}

/** A gain or loss as an amount, green for a gain and red for a loss. */
function GainCell({ gain, digits }: { gain: Gain | null; digits: number }) {
  if (gain === null) return <td className="num">—</td>;
  const cls = gain.amount > 0 ? 'gain' : gain.amount < 0 ? 'loss' : '';
  return <td className={`num nowrap ${cls}`}>{signed(gain.amount, digits)}</td>;
}

/** A gain or loss as a percentage, green for a gain and red for a loss. */
function GainPctCell({ gain }: { gain: Gain | null }) {
  const pct = gainPct(gain);
  if (pct === null) return <td className="num">—</td>;
  const cls = pct > 0 ? 'gain' : pct < 0 ? 'loss' : '';
  return <td className={`num nowrap ${cls}`}>{signed(pct, 2)}%</td>;
}

// ---- table ------------------------------------------------------------------------------------------------------

type SortKey = 'name' | 'marketValue' | 'bookValue' | 'totalGain' | 'totalGainPct' | 'dayGain' | 'dayGainPct';

interface Sort {
  key: SortKey;
  direction: 'asc' | 'desc';
}

const DEFAULT_SORT: Sort = { key: 'marketValue', direction: 'desc' };

/** The value a row is sorted on; null (unknown) sorts last in either direction. */
function sortValue(r: Row, key: SortKey): string | number | null {
  switch (key) {
    case 'name': return r.name;
    case 'marketValue': return r.marketValue;
    case 'bookValue': return r.bookValue;
    case 'totalGain': return totalGain(r)?.amount ?? null;
    case 'totalGainPct': return gainPct(totalGain(r));
    case 'dayGain': return r.dayGain;
    case 'dayGainPct': return gainPct(dayGain(r));
  }
}

function compareRows(a: Row, b: Row, sort: Sort): number {
  const x = sortValue(a, sort.key);
  const y = sortValue(b, sort.key);
  if (x === null || y === null) return x === y ? 0 : x === null ? 1 : -1;
  const order = typeof x === 'string' ? x.localeCompare(y as string) : x - (y as number);
  return (sort.direction === 'asc' ? order : -order) || a.name.localeCompare(b.name);
}

/** The cash balance of one portfolio in one currency. */
interface CashRow {
  portfolioId: number;
  portfolioName: string;
  amount: number;
}

/** The columns of the holdings table; the Portfolio column is left out when grouped by portfolio. */
const columns = (grouped: boolean) => (grouped ? 10 : 11);

/** The empty cells under the Portfolio, Quantity and Price columns of a total row. */
function Pad({ grouped }: { grouped: boolean }) {
  return grouped ? <><td /><td /></> : <><td /><td /><td /></>;
}

/** A currency's rows and cash split by portfolio, the portfolio with the largest market value first. */
function byPortfolio(rows: Row[], cash: CashRow[] | null) {
  const parts = new Map<number, { id: number; name: string; rows: Row[]; cash: CashRow[] | null }>();
  const part = (id: number, name: string) => {
    if (!parts.has(id)) parts.set(id, { id, name, rows: [], cash: cash === null ? null : [] });
    return parts.get(id)!;
  };
  rows.forEach((r) => part(r.portfolioId, r.portfolioName).rows.push(r));
  (cash ?? []).forEach((c) => part(c.portfolioId, c.portfolioName).cash!.push(c));
  // largest portfolio first (by market value, cash included); one with no known value last, ties by name
  const value = (p: { rows: Row[]; cash: CashRow[] | null }) => sectionTotals(p.rows, p.cash).marketValue;
  return [...parts.values()].sort((a, b) => {
    const va = value(a), vb = value(b);
    if (va === null || vb === null) return va === vb ? a.name.localeCompare(b.name) : va === null ? 1 : -1;
    return vb - va || a.name.localeCompare(b.name);
  });
}

/** The cash rows (one per portfolio, by portfolio name) and the totals of a currency's holdings and cash. */
function sectionTotals(sorted: Row[], cash: CashRow[] | null) {
  const cashRows = [...(cash ?? [])].sort((x, y) => x.portfolioName.localeCompare(y.portfolioName));
  const holdingsValue = sumKnown(sorted.map((r) => r.marketValue));
  const cashTotal = cash === null ? null : cash.reduce((n, c) => n + c.amount, 0);
  const marketValue = cashTotal === null ? holdingsValue : (holdingsValue ?? 0) + cashTotal;
  const holdingsBook = sumKnown(sorted.map((r) => r.bookValue));
  const bookValue = cashTotal === null ? holdingsBook : (holdingsBook ?? 0) + cashTotal;
  // cash is worth the same as its book value, so it adds nothing to the gain but does add to what it is a percentage of
  const total = sumGains([...sorted.map(totalGain), ...(cashTotal === null ? [] : [{ amount: 0, base: cashTotal }])]);
  const day = sumGains(sorted.map(dayGain));
  const incomplete = sorted.some((r) => r.marketValue === null || r.bookValue === null || r.dayGain === null);
  return { cashRows, marketValue, bookValue, total, day, incomplete };
}

/** The totals of every currency added up in the reference currency, as the same amounts a currency's total shows. */
function grandAmounts(totals: HoldingTotals) {
  const t = totals.total;
  return {
    marketValue: t.marketValue, bookValue: t.bookValue,
    total: { amount: t.gain, base: t.gainBase } as Gain, day: { amount: t.dayGain, base: t.dayBase } as Gain,
  };
}

function grandNote(totals: HoldingTotals): string | null {
  if (totals.missingRates.length > 0) {
    return `No exchange rate to ${totals.referenceCurrency} for ${totals.missingRates.join(', ')}, so left out of the grand total.`;
  }
  return totals.complete ? null : 'Holdings with no price, no trades or no earlier price are left out of the totals that need them.';
}

/** Mobile: the grand total as a card like a currency's Total card. */
function GrandTotalCards({ totals, digits, gainLabel, showCash }: { totals: HoldingTotals; digits: number; gainLabel: string; showCash: boolean }) {
  const code = totals.referenceCurrency;
  const { marketValue, bookValue, total, day } = grandAmounts(totals);
  const note = grandNote(totals);
  return (
    <section className="holding-cards" aria-label="Grand total">
      <article className={`holding-card hc-total hc-grand${showCash ? ' hc-withcash' : ''}`}>
        <h4>Grand Total in {code}</h4>
        <div className="hc-body">
          <dl className="hc-left">
            {showCash && <div className="hc-item"><dt>Cash</dt><dd>{money(plain(totals.total.cash, digits), code)}</dd></div>}
            <div className="hc-item"><dt>Book Value</dt><dd>{money(plain(bookValue, digits), code)}</dd></div>
          </dl>
          <dl className="hc-right">
            <div className="hc-item hc-mkt"><dt>{showCash ? 'Mkt Value (incl. cash)' : 'Mkt Value'}</dt><dd className="hc-big">{money(plain(marketValue, digits), code)}</dd></div>
            <CardGain label={gainLabel} gain={day} digits={digits} code={code} />
            <CardGain label="Total Δ" gain={total} digits={digits} code={code} />
          </dl>
        </div>
      </article>
      {note && <p className="muted">{note}</p>}
    </section>
  );
}

/** Desktop: the grand total's key figures in large text. */
function GrandSummary({ totals, digits, gainLabel, showCash }: { totals: HoldingTotals; digits: number; gainLabel: string; showCash: boolean }) {
  const code = totals.referenceCurrency;
  const { marketValue, bookValue, total, day } = grandAmounts(totals);
  const gainItem = (label: string, gain: Gain) => {
    const pct = gainPct(gain);
    const cls = gain.amount > 0 ? 'gain' : gain.amount < 0 ? 'loss' : '';
    return (
      <div className={`gs-item ${cls}`}>
        <dt>{label}</dt>
        <dd>{pct === null ? '—' : `${signed(pct, 2)}%`} <span className="gs-small">{money(signed(gain.amount, digits), code)}</span></dd>
      </div>
    );
  };
  return (
    <section className="grand-summary" aria-label="Grand total summary">
      <dl className="gs-left">
        {showCash && <div className="gs-item"><dt>Cash</dt><dd>{money(plain(totals.total.cash, digits), code)}</dd></div>}
        <div className="gs-item"><dt>Book Value</dt><dd>{money(plain(bookValue, digits), code)}</dd></div>
      </dl>
      <dl className="gs-mid">
        {gainItem(gainLabel.replace('Δ', 'Change'), day)}
        {gainItem('Total Change', total)}
      </dl>
      <dl className="gs-right">
        <div className="gs-item gs-main"><dt>{showCash ? 'Mkt Value (incl. cash)' : 'Mkt Value'}</dt><dd>{money(plain(marketValue, digits), code)}</dd></div>
      </dl>
    </section>
  );
}

/** Desktop: the grand total as a section of the holdings table, in the same columns as a currency's Total row. */
function GrandTotalSection({ totals, digits, gainLabel, showCash, grouped }: { totals: HoldingTotals; digits: number; gainLabel: string; showCash: boolean; grouped: boolean }) {
  const code = totals.referenceCurrency;
  const cash = totals.total.cash;
  const { marketValue, bookValue, total, day } = grandAmounts(totals);
  const note = grandNote(totals);
  return (
    <tbody className="currency-section" aria-label="Grand total">
      <tr className="section-title">
        <th colSpan={columns(grouped)}><h3>Grand Total in {code}</h3></th>
      </tr>
      <tr className="section-head">
        <th>Name</th>{!grouped && <th>Portfolio</th>}<th className="num">Quantity</th><th className="num">Price</th>
        <th className="num">Mkt Value</th><th className="num">Avg Price</th><th className="num">Book Value</th>
        <th className="num">{`Δ ${code}`}</th><th className="num">Δ %</th>
        <th className="num">{`${gainLabel} ${code}`}</th><th className="num">{`${gainLabel} %`}</th>
      </tr>
      {showCash && (
        <>
          <tr>
            <td>Investments</td>
            <Pad grouped={grouped} />
            <td className="num">{plain(marketValue - cash, digits)}</td>
            <td />
            <td className="num">{plain(bookValue - cash, digits)}</td>
            <GainCell gain={{ amount: total.amount, base: total.base === null ? null : total.base - cash }} digits={digits} />
            <GainPctCell gain={{ amount: total.amount, base: total.base === null ? null : total.base - cash }} />
            <GainCell gain={day} digits={digits} />
            <GainPctCell gain={day} />
          </tr>
          <tr>
            <td>Cash</td>
            <Pad grouped={grouped} />
            <td className="num">{plain(cash, digits)}</td>
            <td />
            <td className="num">{plain(cash, digits)}</td>
            <Pad grouped={grouped} /><td />
          </tr>
        </>
      )}
      <tr className="total">
        <th scope="row">Total</th>
        <Pad grouped={grouped} />
        <td className="num">{plain(marketValue, digits)}</td>
        <td />
        <td className="num">{plain(bookValue, digits)}</td>
        <GainCell gain={total} digits={digits} />
        <GainPctCell gain={total} />
        <GainCell gain={day} digits={digits} />
        <GainPctCell gain={day} />
      </tr>
      {note && (
        <tr className="section-note"><td colSpan={columns(grouped)} className="muted">{note}</td></tr>
      )}
    </tbody>
  );
}

/** A gain as a percentage (large) over the amount (small), green or red; for the cards. */
function CardGain({ label, gain, digits, code }: { label: string; gain: Gain | null; digits: number; code: string }) {
  const pct = gainPct(gain);
  const cls = gain === null ? '' : gain.amount > 0 ? 'gain' : gain.amount < 0 ? 'loss' : '';
  return (
    <div className={`hc-item hc-gain ${cls}`}>
      <dt>{label}</dt>
      <dd className="hc-big">{pct === null ? '—' : `${signed(pct, 2)}%`}</dd>
      <dd className="hc-small">{gain === null ? '' : money(signed(gain.amount, digits), code)}</dd>
    </div>
  );
}

function sortOptions(gainLabel: string): [SortKey, string][] {
  return [
    ['name', 'Name'], ['marketValue', 'Mkt Value'], ['bookValue', 'Book Value'],
    ['totalGain', 'Total Δ'], ['totalGainPct', 'Total Δ %'], ['dayGain', gainLabel], ['dayGainPct', `${gainLabel} %`],
  ];
}

/** One currency's holdings as cards, for narrow screens: the security's name, then its figures in two groups. */
function HoldingsCards({ rows, code, title, gainLabel, digits, cash, sort, onSort, showTotal, grouped }: {
  rows: Row[]; code: string; title: ReactNode; gainLabel: string; digits: number; cash: CashRow[] | null; sort: Sort; onSort: (key: SortKey) => void;
  /** false when the grand total says the same (a single currency) */
  showTotal: boolean;
  /** split the currency's holdings into one block per portfolio, each with its own subtotal */
  grouped: boolean;
}) {
  const sorted = useMemo(() => [...rows].sort((a, b) => compareRows(a, b, sort)), [rows, sort]);
  const { cashRows, marketValue, bookValue, total, day, incomplete } = sectionTotals(sorted, cash);

  const holdingCard = (r: Row) => (
    <article className="holding-card" key={r.key}>
      <h4>{r.name}</h4>
      {!grouped && <p className="hc-sub muted">{r.portfolioName}</p>}
      <div className="hc-body">
        <dl className="hc-left">
          <div className="hc-item"><dt>Qty</dt><dd>{qty(r.quantity)}</dd></div>
          <div className="hc-item"><dt>Price</dt><dd title={priceTitle(r)}>{money(priceText(r.price), code)}</dd></div>
          <div className="hc-item"><dt>Book Value</dt><dd>{money(plain(r.bookValue, digits), code)}</dd></div>
          <div className="hc-item"><dt>Avg Price</dt><dd>{money(priceText(averagePrice(r)), code)}</dd></div>
          <div className="hc-asof">{priceFromText(r)}</div>
        </dl>
        <dl className="hc-right">
          <div className="hc-item hc-mkt"><dt>Mkt Value</dt><dd className="hc-big">{money(plain(r.marketValue, digits), code)}</dd></div>
          <CardGain label={gainLabel} gain={dayGain(r)} digits={digits} code={code} />
          <CardGain label="Total Δ" gain={totalGain(r)} digits={digits} code={code} />
        </dl>
      </div>
    </article>
  );
  const cashCard = (c: CashRow) => (
    <article className="holding-card hc-cash" key={`cash-${c.portfolioId}`}>
      <h4>Cash</h4>
      {!grouped && <p className="hc-sub muted">{c.portfolioName}</p>}
      <p className="hc-big">{money(plain(c.amount, digits), code)}</p>
    </article>
  );

  return (
    <section className="holding-cards" aria-label={code || 'No currency'}>
      <h3>{title}</h3>

      {showTotal && <article className={`holding-card hc-total${cash !== null ? ' hc-withcash' : ''}`}>
        <h4>Total {code}</h4>
        <div className="hc-body">
          <dl className="hc-left">
            {cash !== null && <div className="hc-item"><dt>Cash</dt><dd>{money(plain(cashRows.reduce((n, c) => n + c.amount, 0), digits), code)}</dd></div>}
            <div className="hc-item"><dt>Book Value</dt><dd>{money(plain(bookValue, digits), code)}</dd></div>
          </dl>
          <dl className="hc-right">
            <div className="hc-item hc-mkt"><dt>{cash !== null ? 'Mkt Value (incl. cash)' : 'Mkt Value'}</dt><dd className="hc-big">{money(plain(marketValue, digits), code)}</dd></div>
            <CardGain label={gainLabel} gain={day} digits={digits} code={code} />
            <CardGain label="Total Δ" gain={total} digits={digits} code={code} />
          </dl>
        </div>
      </article>}
      {incomplete && showTotal && (
        <p className="muted">Holdings with no price, no trades or no earlier price are left out of the totals that need them.</p>
      )}

      <div className="card-sort">
        <label htmlFor={`sort-${code}`}>Sort by</label>
        <select id={`sort-${code}`} value={sort.key} onChange={(e) => {
          // choosing another column sorts it in its default direction
          if (e.target.value !== sort.key) onSort(e.target.value as SortKey);
        }}>
          {sortOptions(gainLabel).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
        <button type="button" className="icon-btn" onClick={() => onSort(sort.key)}
                title={sort.direction === 'asc' ? 'Ascending' : 'Descending'}
                aria-label={sort.direction === 'asc' ? 'Ascending: reverse the order' : 'Descending: reverse the order'}>
          {sort.direction === 'asc' ? '▲' : '▼'}
        </button>
      </div>

      {grouped ? byPortfolio(sorted, cashRows).map((part) => {
        const t = sectionTotals(part.rows, part.cash);
        return (
          <Fragment key={part.id}>
            <h4 className="hc-portfolio">{part.name}</h4>
            {part.rows.length + (part.cash?.length ?? 0) > 1 && (
              <article className={`holding-card hc-total hc-subtotal${part.cash !== null ? ' hc-withcash' : ''}`}>
                <h4>Sub Total {code}</h4>
                <div className="hc-body">
                  <dl className="hc-left">
                    {part.cash !== null && <div className="hc-item"><dt>Cash</dt><dd>{money(plain(part.cash.reduce((n, c) => n + c.amount, 0), digits), code)}</dd></div>}
                    <div className="hc-item"><dt>Book Value</dt><dd>{money(plain(t.bookValue, digits), code)}</dd></div>
                  </dl>
                  <dl className="hc-right">
                    <div className="hc-item hc-mkt"><dt>{part.cash !== null ? 'Mkt Value (incl. cash)' : 'Mkt Value'}</dt><dd className="hc-big">{money(plain(t.marketValue, digits), code)}</dd></div>
                    <CardGain label={gainLabel} gain={t.day} digits={digits} code={code} />
                    <CardGain label="Total Δ" gain={t.total} digits={digits} code={code} />
                  </dl>
                </div>
              </article>
            )}
            {part.rows.map(holdingCard)}
            {part.cash?.map(cashCard)}
          </Fragment>
        );
      }) : (
        <>
          {sorted.map(holdingCard)}
          {cashRows.map(cashCard)}
        </>
      )}
    </section>
  );
}

/**
 * One currency's section of the holdings table: a title, the column headers, the rows and the totals.
 * The sections share one table, so that their columns are the same width.
 * `cash` are the balances to show as last rows (one per portfolio) and add to the market and book value totals; null to leave them out.
 */
function HoldingsSection({ rows, code, title, gainLabel, digits, cash, sort, onSort, showTotal, grouped }: {
  rows: Row[]; code: string; title: ReactNode; gainLabel: string; digits: number; cash: CashRow[] | null; sort: Sort; onSort: (key: SortKey) => void;
  /** false when the grand total says the same (a single currency) */
  showTotal: boolean;
  /** split the currency's holdings into one block per portfolio, each with its own subtotal */
  grouped: boolean;
}) {
  const sorted = useMemo(() => [...rows].sort((a, b) => compareRows(a, b, sort)), [rows, sort]);

  /** A header that sorts the rows within each portfolio when clicked. */
  const sortable = (key: SortKey, label: string, num = true) => (
    <th className={`sortable${num ? ' num' : ''}`} aria-sort={sort.key !== key ? undefined : sort.direction === 'asc' ? 'ascending' : 'descending'}>
      <button type="button" onClick={() => onSort(key)} title={`Sort by ${label}`}>
        {label}{sort.key === key && <span aria-hidden="true">{sort.direction === 'asc' ? ' ▲' : ' ▼'}</span>}
      </button>
    </th>
  );
  const { cashRows, marketValue, bookValue, total, day, incomplete } = sectionTotals(sorted, cash);

  const holdingRow = (r: Row) => (
    <tr key={r.key}>
      <td className={grouped ? 'indent' : undefined}>{r.name}</td>
      {!grouped && <td>{r.portfolioName}</td>}
      <td className="num">{qty(r.quantity)}</td>
      <td className="num" title={priceTitle(r)}>{priceText(r.price)}</td>
      <td className="num">{plain(r.marketValue, digits)}</td>
      <td className="num">{priceText(averagePrice(r))}</td>
      <td className="num">{plain(r.bookValue, digits)}</td>
      <GainCell gain={totalGain(r)} digits={digits} />
      <GainPctCell gain={totalGain(r)} />
      <GainCell gain={dayGain(r)} digits={digits} />
      <GainPctCell gain={dayGain(r)} />
    </tr>
  );
  const cashRow = (c: CashRow) => (
    <tr key={`cash-${c.portfolioId}`}>
      <td className={grouped ? 'indent' : undefined}>Cash</td>
      {!grouped && <td>{c.portfolioName}</td>}
      <td /><td />
      <td className="num">{plain(c.amount, digits)}</td>
      <td />
      <td className="num">{plain(c.amount, digits)}</td>
      <Pad grouped={grouped} /><td />
    </tr>
  );

  return (
    <tbody className="currency-section" aria-label={code || 'No currency'}>
      <tr className="section-title">
        <th colSpan={columns(grouped)}><h3>{title}</h3></th>
      </tr>
      <tr className="section-head">
        {sortable('name', 'Name', false)}
        {!grouped && <th>Portfolio</th>}
        <th className="num">Quantity</th>
        <th className="num">Price</th>
        {sortable('marketValue', 'Mkt Value')}
        <th className="num">Avg Price</th>
        {sortable('bookValue', 'Book Value')}
        {sortable('totalGain', `Δ ${code}`.trim())}
        {sortable('totalGainPct', 'Δ %')}
        {sortable('dayGain', `${gainLabel} ${code}`.trim())}
        {sortable('dayGainPct', `${gainLabel} %`)}
      </tr>
      {grouped ? byPortfolio(sorted, cashRows).map((part) => {
        const t = sectionTotals(part.rows, part.cash);
        return (
          <Fragment key={part.id}>
            <tr className="portfolio-title"><th colSpan={columns(grouped)}>{part.name}</th></tr>
            {part.rows.map(holdingRow)}
            {part.cash?.map(cashRow)}
            <tr className="subtotal">
              <th scope="row">Subtotal</th>
              <Pad grouped={grouped} />
              <td className="num">{plain(t.marketValue, digits)}</td>
              <td />
              <td className="num">{plain(t.bookValue, digits)}</td>
              <GainCell gain={t.total} digits={digits} />
              <GainPctCell gain={t.total} />
              <GainCell gain={t.day} digits={digits} />
              <GainPctCell gain={t.day} />
            </tr>
          </Fragment>
        );
      }) : (
        <>
          {sorted.map(holdingRow)}
          {cashRows.map(cashRow)}
        </>
      )}
      {showTotal && <tr className="total">
        <th scope="row">Total</th>
        <Pad grouped={grouped} />
        <td className="num">{plain(marketValue, digits)}</td>
        <td />
        <td className="num">{plain(bookValue, digits)}</td>
        <GainCell gain={total} digits={digits} />
        <GainPctCell gain={total} />
        <GainCell gain={day} digits={digits} />
        <GainPctCell gain={day} />
      </tr>}
      {incomplete && showTotal && (
        <tr className="section-note">
          <td colSpan={columns(grouped)} className="muted">
            Holdings with no price, no trades or no earlier price are left out of the totals that need them.
          </td>
        </tr>
      )}
    </tbody>
  );
}

// ---- page -------------------------------------------------------------------------------------------------------

export default function HoldingsPage() {
  const { portfolios, error: portfoliosError, entries, childrenOf, selected } = usePortfolios();
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  // today, or the Friday if it is a weekend
  const [asOf, setAsOf] = useState(() => latestWorkingDay(today()));
  /** the earlier date the holdings are compared with; always before asOf (or empty while being typed) */
  const [versusDate, setVersusDate] = useState(() => previousWorkingDay(latestWorkingDay(today())));
  const [versusError, setVersusError] = useState<string | null>(null);
  const [holdings, setHoldings] = useState<Holding[] | null>(null);
  const [showCash, setShowCash] = useState(true);
  /** the holdings are always shown grouped by portfolio */
  const groupByPortfolio = true;
  /** graph view: count only the ticked holdings (those not in excludedHoldings, as "portfolioId:securityId"); the filter section can be collapsed */
  /** whether the Filters panel is expanded (the ticks apply either way) */
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [excludedHoldings, setExcludedHoldings] = useState<Set<string>>(new Set());
  /** the holdings as a table (or cards on a narrow screen), or as a graph */
  const [view, setView] = useState<'table' | 'graph'>('table');
  /** the sort of each currency's section, by currency code; a section not in here has the default sort */
  const [sorts, setSorts] = useState<Record<string, Sort>>({});
  /** cash balances on the as-of date, per currency and portfolio; null until loaded */
  const [cash, setCash] = useState<Map<string, CashRow[]> | null>(null);
  const [grand, setGrand] = useState<HoldingTotals | null>(null);
  const [error, setError] = useState<string | null>(null);
  const mobile = useMediaQuery(MOBILE_QUERY);
  const [refreshing, setRefreshing] = useState(false);
  const [refreshNotice, setRefreshNotice] = useState<string | null>(null);
  /** bumped to reload the holdings after the prices have been refreshed */
  const [reload, setReload] = useState(0);

  /** the currency totals are shown in; empty until loaded */
  const [refCurrency, setRefCurrency] = useState('');
  const [changingCurrency, setChangingCurrency] = useState(false);

  useEffect(() => {
    api.getReferenceCurrency().then((r) => setRefCurrency(r.referenceCurrency))
      .catch(() => { /* the dropdown stays disabled */ });
  }, []);

  async function changeRefCurrency(code: string) {
    setChangingCurrency(true);
    setError(null);
    try {
      await api.setReferenceCurrency(code);
      setRefCurrency(code);
      // a currency not used before has no exchange rates yet
      await api.refreshFxRates();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not change the reference currency.');
    } finally {
      setReload((n) => n + 1);
      setChangingCurrency(false);
    }
  }

  async function getLatestPrices() {
    setRefreshing(true);
    setRefreshNotice(null);
    setError(null);
    try {
      const result = await api.refreshPrices();
      setRefreshNotice(`${result.pricesStored} price${result.pricesStored === 1 ? '' : 's'} added or updated`
        + (result.securitiesFailed > 0 ? `; ${result.securitiesFailed} security(ies) could not be updated.` : '.'));
      setReload((n) => n + 1);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not refresh the prices.');
    } finally {
      setRefreshing(false);
    }
  }

  useEffect(() => {
    api.listCurrencies().then(setCurrencies).catch(() => { /* values are still shown, to 2 decimals */ });
  }, []);

  const selectedId = selected?.id;

  // if the As Of date moves to or before the versus date, the versus date goes back to the working day before it
  useEffect(() => {
    if (asOf && versusDate && versusDate >= asOf) {
      setVersusDate(previousWorkingDay(asOf));
      setVersusError(null);
    }
  }, [asOf, versusDate]);

  // the graph needs a period of at least a week: a shorter one is widened to 1 week
  useEffect(() => {
    if (view === 'graph' && asOf && versusDate && versusDate < asOf && versusDate > addDays(asOf, -7)) {
      setVersusDate(addDays(asOf, -7));
      setVersusError(null);
    }
  }, [view, asOf, versusDate]);

  /**
   * Moves the As Of date, and the versus date with it so that the number of working days between them stays the same:
   * the working days between the two dates are counted, and the versus date is that many working days before the new As Of date.
   */
  function moveAsOf(newAsOf: string) {
    if (asOf && versusDate && versusDate < asOf) {
      setVersusDate(minusWorkingDays(newAsOf, workingDaysBetween(versusDate, asOf)));
      setVersusError(null);
    }
    setAsOf(newAsOf);
  }

  function onVersusChange(value: string) {
    if (value && asOf && value >= asOf) {
      setVersusError('The versus date must be earlier than the As Of date.');
      return; // rejected: the field keeps its date
    }
    setVersusError(null);
    setVersusDate(value);
  }

  // what the gain columns are called: Day Δ for the usual comparison with the previous working day
  const gainLabel = !asOf || !versusDate || versusDate === previousWorkingDay(asOf)
    ? 'Day Δ'
    : `Δ vs ${new Date(`${versusDate}T00:00:00`).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })}`;

  // reloaded when the portfolio or the dates change
  useEffect(() => {
    setHoldings(null);
    if (!asOf || !versusDate || versusDate >= asOf || selectedId === undefined) return;
    let stale = false;
    setError(null);
    // the server returns the holdings of the portfolio and of all its sub-portfolios
    api.listHoldings(selectedId, asOf, versusDate)
      .then((loaded) => { if (!stale) setHoldings(loaded); })
      .catch((err) => {
        if (!stale) setError(err instanceof Error ? err.message : 'Could not load holdings.');
      });
    return () => { stale = true; };
  }, [selectedId, asOf, versusDate, reload]);

  // the holdings that can be ticked in the graph view: one for each portfolio and security
  const filterChoices = useMemo(() => {
    const byKey = new Map<string, HoldingChoice>();
    for (const h of holdings ?? []) {
      byKey.set(`${h.portfolioId}:${h.securityId}`, {
        key: `${h.portfolioId}:${h.securityId}`, portfolioId: h.portfolioId, portfolioName: h.portfolioName, securityName: h.securityName,
      });
    }
    return [...byKey.values()].sort((a, b) => a.securityName.localeCompare(b.securityName));
  }, [holdings]);
  const graphInclude = excludedHoldings.size === 0 ? undefined : filterChoices.filter((c) => !excludedHoldings.has(c.key)).map((c) => c.key);
  function tickHoldings(keys: string[], ticked: boolean) {
    setExcludedHoldings((prev) => {
      const next = new Set(prev);
      for (const key of keys) {
        if (ticked) next.delete(key); else next.add(key);
      }
      return next;
    });
  }

  // what the table shows with a selection: only the ticked holdings, and the cash of the portfolios that have one
  const shownHoldings = useMemo(
    () => (holdings === null || graphInclude === undefined ? holdings : holdings.filter((h) => graphInclude.includes(`${h.portfolioId}:${h.securityId}`))),
    [holdings, graphInclude],
  );
  const shownCash = useMemo(() => {
    if (cash === null || graphInclude === undefined) return cash;
    const portfolioIds = new Set(graphInclude.map((k) => Number(k.slice(0, k.indexOf(':')))));
    return new Map([...cash].map(([code, rows]) => [code, rows.filter((r) => portfolioIds.has(r.portfolioId))] as const));
  }, [cash, graphInclude]);
  const includeKey = graphInclude === undefined ? '' : graphInclude.join(',');
  // the grand total in the reference currency, from the server (it converts each currency at that day's rate)
  useEffect(() => {
    setGrand(null);
    if (!asOf || !versusDate || versusDate >= asOf || selectedId === undefined || graphInclude?.length === 0) return;
    let stale = false;
    api.getHoldingTotals(selectedId, asOf, versusDate, showCash, graphInclude)
      .then((loaded) => { if (!stale) setGrand(loaded); })
      .catch(() => { /* the per-currency tables still show; the grand total is just left out */ });
    return () => { stale = true; };
  }, [selectedId, asOf, versusDate, showCash, reload, includeKey, refCurrency]);

  // the cash balances, loaded when asked for and reloaded when the portfolio or the date changes
  useEffect(() => {
    setCash(null);
    if (!showCash || !asOf || selectedId === undefined) return;
    let stale = false;
    // one request: the server returns the balances of the portfolio and of all its sub-portfolios
    api.getCashBalances(selectedId, asOf)
      .then((loaded) => {
        if (stale) return;
        // the server returns one balance per portfolio and currency; the table shows a Cash row for each
        const byCurrency = new Map<string, CashRow[]>();
        for (const b of loaded.balances) {
          byCurrency.set(b.currency, [...(byCurrency.get(b.currency) ?? []),
            { portfolioId: b.portfolioId, portfolioName: b.portfolioName, amount: b.amount }]);
        }
        setCash(byCurrency);
      })
      .catch((err) => {
        if (!stale) setError(err instanceof Error ? err.message : 'Could not load cash balances.');
      });
    return () => { stale = true; };
  }, [selectedId, asOf, showCash]);

  // holdings grouped by currency, the largest market value (in the reference currency) first, then by currency code;
  // a currency with only cash gets a group too
  const groups = useMemo(() => {
    const byCurrency = new Map<string, Row[]>();
    for (const r of toRows(shownHoldings ?? [])) byCurrency.set(r.currency, [...(byCurrency.get(r.currency) ?? []), r]);
    if (holdings !== null && showCash && shownCash !== null) {
      for (const [code, balances] of shownCash) if (balances.length > 0 && !byCurrency.has(code)) byCurrency.set(code, []);
    }
    // a currency whose value or exchange rate is not known goes last
    const value = (code: string, rows: Row[]) => {
      const local = sectionTotals(rows, showCash && shownCash !== null ? (shownCash.get(code) ?? []) : null).marketValue;
      const rate = code === grand?.referenceCurrency ? 1 : grand?.currencies.find((c) => c.currency === code)?.fxRate ?? null;
      return local === null || rate === null ? null : local * rate;
    };
    return [...byCurrency.entries()].sort(([a, ra], [b, rb]) => {
      const va = value(a, ra), vb = value(b, rb);
      if (va === null || vb === null) return va === vb ? a.localeCompare(b) : va === null ? 1 : -1;
      return vb - va || a.localeCompare(b);
    });
  }, [shownHoldings, shownCash, showCash, grand]);


  /** Clicking the sorted column reverses it; another column starts ascending by name and descending otherwise. */
  function onSort(code: string, key: SortKey) {
    setSorts((all) => {
      const prev = all[code] ?? DEFAULT_SORT;
      return {
        ...all,
        [code]: prev.key === key
          ? { key, direction: prev.direction === 'asc' ? 'desc' : 'asc' }
          : { key, direction: key === 'name' ? 'asc' : 'desc' },
      };
    });
  }

  const currencyOf = (code: string) => currencies.find((c) => c.code === code);
  /** A currency's heading: its code and name and, unless it is the reference currency, the exchange rate. */
  const currencyTitle = (code: string) => {
    const currency = currencyOf(code);
    const rate = grand === null ? null
      : exchangeRateText(code, grand.referenceCurrency, grand.currencies.find((c) => c.currency === code)?.fxRate ?? null);
    return (
      <>
        {code || 'No currency'}
        {currency && <span className="muted"> — {currency.name}</span>}
        {rate && <span className="muted"> ({rate})</span>}
      </>
    );
  };

  return (
    <main className="page">
      <div className="page-head">
        <h1>Overview</h1>
        <div className="view-toggle" role="group" aria-label="View">
          <button type="button" className="icon-btn" title="Table view" aria-label="Table view"
                  aria-pressed={view === 'table'} onClick={() => setView('table')}>
            <TableIcon size={18} />
          </button>
          <button type="button" className="icon-btn" title="Chart view" aria-label="Chart view"
                  aria-pressed={view === 'graph'} onClick={() => setView('graph')}>
            <ChartIcon size={18} />
          </button>
        </div>
      </div>
      <FormError message={error ?? portfoliosError} />

      {portfolios !== null && entries.length === 0 && (
        <p className="muted">
          You have no portfolios yet. <Link to="/portfolios">Create one</Link> first.
        </p>
      )}

      {entries.length > 0 && (
        <div className="toolbar">
          <div className="field">
            <div className="inline">
              <div className="date-group label-left">
                <label htmlFor="as-of">As of</label>
                <DatePicker id="as-of" value={asOf} max={today()}
                            onChange={(value) => { if (value <= today()) setAsOf(value); }} />
              </div>
              <span className="vs" aria-hidden="true">vs.</span>
              <div className="date-group">
                <label htmlFor="versus" className="sr-only">Versus</label>
                <DatePicker id="versus" value={versusDate} max={asOf ? addDays(asOf, -1) : undefined}
                            invalid={!!versusError} describedBy={versusError ? 'versus-error' : undefined}
                            onChange={onVersusChange} />
              </div>
              <button type="button" className="btn secondary" disabled={asOf === latestWorkingDay(today())}
                      title="The latest working day" onClick={() => moveAsOf(latestWorkingDay(today()))}>
                Latest
              </button>
              <button type="button" className="icon-btn" title="Previous Working Day" aria-label="Previous Working Day"
                      disabled={!asOf} onClick={() => moveAsOf(previousWorkingDay(asOf))}>
                <Chevron direction="left" />
              </button>
              <button type="button" className="icon-btn" title="Next Working Day" aria-label="Next Working Day"
                      disabled={!asOf || nextWorkingDay(asOf) > today()} onClick={() => moveAsOf(nextWorkingDay(asOf))}>
                <Chevron direction="right" />
              </button>
              <div className="range-buttons" role="group" aria-label="Compare with">
                {PERIODS.map(([period, description]) => (
                  <button key={period} type="button" className="range-btn" title={`Compare with ${description}`}
                          disabled={!asOf} aria-pressed={!!asOf && versusDate === minusPeriod(asOf, period)}
                          onClick={() => { setVersusDate(minusPeriod(asOf, period)); setVersusError(null); }}>
                    {period}
                  </button>
                ))}
              </div>
              <div className="toolbar-right">
                {/* on narrow screens the icon replaces the text, which stays for screen readers */}
                <button type="button" className={`btn secondary refresh-btn${refreshing ? ' busy' : ''}`} disabled={refreshing}
                        title="Refresh Prices" onClick={() => void getLatestPrices()}>
                  <RefreshIcon />
                  <span className="refresh-label">{refreshing ? 'Please wait…' : 'Refresh Prices'}</span>
                </button>
                {refreshNotice && !mobile && <p className="muted refresh-notice" role="status">{refreshNotice}</p>}
              </div>
            </div>
            {versusError && <p id="versus-error" className="error" role="alert">{versusError}</p>}
            <div className="checks">
            <label className="check">
              <input type="checkbox" checked={showCash} onChange={(e) => setShowCash(e.target.checked)} />
              Show Cash Balance
            </label>
            {changingCurrency && <p className="muted check" role="status">Getting exchange rates…</p>}
            <label className="check ref-currency">
              Ref Currency:
              <select value={refCurrency} disabled={!refCurrency || changingCurrency || currencies.length === 0}
                      onChange={(e) => void changeRefCurrency(e.target.value)}>
                {currencies.map((c) => <option key={c.code} value={c.code} title={c.name}>{c.code}</option>)}
              </select>
            </label>
            </div>
          </div>
        </div>
      )}

      {/* on a narrow screen the result of the refresh is a message box rather than a line on the page */}
      <MessageDialog open={mobile && refreshNotice !== null} title="Latest Prices" onClose={() => setRefreshNotice(null)}>
        <p>{refreshNotice}</p>
      </MessageDialog>

      {selected && (
        <section className="holding-filter" aria-label="Filters">
          <div className="holding-filter-head">
            <h3>
              Filters
              {holdings !== null && (
                <span className="muted filter-count">
                  {' '}({filterChoices.filter((c) => !excludedHoldings.has(c.key)).length} of {filterChoices.length}{' '}
                  {filterChoices.length === 1 ? 'holding' : 'holdings'} shown)
                </span>
              )}
            </h3>
            <button type="button" className="icon-btn" aria-expanded={filtersOpen} aria-label={filtersOpen ? 'Collapse filters' : 'Expand filters'}
                    title={filtersOpen ? 'Collapse filters' : 'Expand filters'} onClick={() => setFiltersOpen((open) => !open)}>
              {filtersOpen ? '▾' : '▸'}
            </button>
          </div>
          {filtersOpen && (
            <>
              {holdings === null && <p className="muted">Loading…</p>}
              {holdings !== null && filterChoices.length === 0 && <p className="muted">No holdings on {localeDate(asOf)}.</p>}
              <HoldingFilterTree root={selected} childrenOf={childrenOf} choices={filterChoices} excluded={excludedHoldings} onTick={tickHoldings} />
            </>
          )}
        </section>
      )}
      {selected && graphInclude !== undefined && graphInclude.length === 0 && holdings !== null && (
        <p className="muted">Tick at least one holding to show the {view === 'graph' ? 'graph' : 'holdings'}.</p>
      )}
      {selected && view === 'graph' && asOf && versusDate && versusDate < asOf && !(graphInclude !== undefined && (graphInclude.length === 0 || holdings === null)) && (
        <HoldingsGraph portfolioId={selected.id} from={versusDate} to={asOf} includeCash={showCash} include={graphInclude}
                       version={reload} />
      )}
      {selected && view === 'table' && !(graphInclude !== undefined && graphInclude.length === 0) && (
        <section>
          {!error && asOf && versusDate && (holdings === null || (showCash && cash === null)) && <p className="muted">Loading…</p>}
          {holdings !== null && (!showCash || cash !== null) && groups.length === 0 && (
            <p className="muted">No holdings on {localeDate(asOf)}.</p>
          )}
          {groups.length > 0 && mobile && grand !== null && (
            <GrandTotalCards totals={grand} digits={currencyOf(grand.referenceCurrency)?.minorUnits ?? 2} gainLabel={gainLabel} showCash={showCash} />
          )}
          {groups.length > 0 && mobile && groups.map(([code, rows]) => {
            const currency = currencyOf(code);
            return (
              <HoldingsCards key={code} rows={rows} code={code} gainLabel={gainLabel} digits={currency?.minorUnits ?? 2}
                             title={currencyTitle(code)}
                             cash={showCash && shownCash !== null ? (shownCash.get(code) ?? []) : null}
                             sort={sorts[code] ?? DEFAULT_SORT} onSort={(key) => onSort(code, key)}
                             showTotal={groups.length > 1 || grand === null || grand.missingRates.length > 0}
                             grouped={groupByPortfolio} />
            );
          })}
          {groups.length > 0 && !mobile && grand !== null && (
            <GrandSummary totals={grand} digits={currencyOf(grand.referenceCurrency)?.minorUnits ?? 2} gainLabel={gainLabel} showCash={showCash} />
          )}
          {groups.length > 0 && !mobile && (
            <div className="table-scroll">
              <table className="holdings">
                {grand !== null && (
                  <GrandTotalSection totals={grand} digits={currencyOf(grand.referenceCurrency)?.minorUnits ?? 2} gainLabel={gainLabel} showCash={showCash} grouped={groupByPortfolio} />
                )}
                {groups.map(([code, rows]) => {
                  const currency = currencyOf(code);
                  return (
                    <HoldingsSection key={code} rows={rows} code={code} gainLabel={gainLabel} digits={currency?.minorUnits ?? 2}
                                     title={currencyTitle(code)}
                                     cash={showCash && shownCash !== null ? (shownCash.get(code) ?? []) : null}
                                     sort={sorts[code] ?? DEFAULT_SORT} onSort={(key) => onSort(code, key)}
                             showTotal={groups.length > 1 || grand === null || grand.missingRates.length > 0}
                             grouped={groupByPortfolio} />
                  );
                })}
              </table>
            </div>
          )}
        </section>
      )}
    </main>
  );
}
