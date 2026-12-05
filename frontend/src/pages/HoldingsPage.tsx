import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, type Currency, type Holding } from '../api';
import { localeDate } from '../dates';
import { FormError } from '../components/ui';
import { usePortfolios } from '../PortfolioContext';
import { leafIdsUnder } from '../portfolios';

/** Today's date in the browser's time zone, as yyyy-mm-dd. */
function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

/** The date (yyyy-mm-dd) a number of days before or after the given one. */
function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d + days).toLocaleDateString('sv-SE');
}

function Chevron({ direction }: { direction: 'left' | 'right' }) {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5"
         strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={direction === 'left' ? 'M15 18l-6-6 6-6' : 'M9 18l6-6-6-6'} />
    </svg>
  );
}

// ---- rows -------------------------------------------------------------------------------------------------------

/** One security in one currency, added up over every portfolio under the selected one. */
interface Row {
  securityId: number;
  name: string;
  currency: string; // '' if the security has none
  quantity: number;
  price: number | null;
  priceDate: string | null;
  marketValue: number | null;
  bookValue: number | null;
  /** change in value since the previous price; null if there is none */
  dayGain: number | null;
  /** value at the previous price, which the day gain is a percentage of */
  dayBase: number | null;
}

function toRows(holdings: Holding[]): Row[] {
  const bySecurity = new Map<number, Row>();
  for (const h of holdings) {
    const dayBase = h.previousPrice === null ? null : h.quantity * h.previousPrice;
    const row = bySecurity.get(h.securityId);
    if (!row) {
      bySecurity.set(h.securityId, {
        securityId: h.securityId, name: h.securityName, currency: h.currency ?? '', quantity: h.quantity,
        price: h.price, priceDate: h.priceDate, marketValue: h.marketValue, bookValue: h.bookValue,
        dayGain: h.dayGain, dayBase,
      });
      continue;
    }
    // the same security in another portfolio: add up (a figure is only known if it is known in every portfolio)
    row.quantity += h.quantity;
    row.marketValue = row.marketValue === null || h.marketValue === null ? null : row.marketValue + h.marketValue;
    row.bookValue = row.bookValue === null || h.bookValue === null ? null : row.bookValue + h.bookValue;
    row.dayGain = row.dayGain === null || h.dayGain === null ? null : row.dayGain + h.dayGain;
    row.dayBase = row.dayBase === null || dayBase === null ? null : row.dayBase + dayBase;
  }
  return [...bySecurity.values()];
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
  return n.toLocaleString(undefined, { maximumFractionDigits: 6 });
}

function priceText(n: number | null): string {
  return n === null ? '—' : n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 4 });
}

/** A gain or loss as amount and percentage, green for a gain and red for a loss. */
function GainCell({ gain, digits }: { gain: Gain | null; digits: number }) {
  if (gain === null) return <td className="num">—</td>;
  const cls = gain.amount > 0 ? 'gain' : gain.amount < 0 ? 'loss' : '';
  const pct = gain.base === null || gain.base === 0 ? null : (gain.amount / gain.base) * 100;
  return (
    <td className={`num nowrap ${cls}`}>
      {signed(gain.amount, digits)}
      {pct !== null && ` (${signed(pct, 2)}%)`}
    </td>
  );
}

// ---- table ------------------------------------------------------------------------------------------------------

/** `cash` is the cash balance to show as a last row and add to the market and book value totals; null to leave it out. */
function HoldingsTable({ rows, digits, cash }: { rows: Row[]; digits: number; cash: number | null }) {
  const sorted = useMemo(() => [...rows].sort((a, b) => a.name.localeCompare(b.name)), [rows]);
  const holdingsValue = sumKnown(sorted.map((r) => r.marketValue));
  const marketValue = cash === null ? holdingsValue : (holdingsValue ?? 0) + cash;
  const holdingsBook = sumKnown(sorted.map((r) => r.bookValue));
  const bookValue = cash === null ? holdingsBook : (holdingsBook ?? 0) + cash;
  // cash is worth the same as its book value, so it adds nothing to the gain but does add to what it is a percentage of
  const total = sumGains([...sorted.map(totalGain), ...(cash === null ? [] : [{ amount: 0, base: cash }])]);
  const day = sumGains(sorted.map(dayGain));
  const incomplete = sorted.some((r) => r.marketValue === null || r.bookValue === null || r.dayGain === null);

  return (
    <>
      <div className="table-scroll">
        <table className="holdings">
          <thead>
            <tr>
              <th>Name</th>
              <th className="num">Quantity</th>
              <th className="num">Price</th>
              <th className="num">Mkt Value</th>
              <th className="num">Book Value</th>
              <th className="num">Total Gain</th>
              <th className="num">Day Gain</th>
              <th>Latest</th>
            </tr>
          </thead>
          <tbody>
            {sorted.map((r) => (
              <tr key={r.securityId}>
                <td>{r.name}</td>
                <td className="num">{qty(r.quantity)}</td>
                <td className="num">{priceText(r.price)}</td>
                <td className="num">{plain(r.marketValue, digits)}</td>
                <td className="num">{plain(r.bookValue, digits)}</td>
                <GainCell gain={totalGain(r)} digits={digits} />
                <GainCell gain={dayGain(r)} digits={digits} />
                <td className="nowrap">{r.priceDate ? localeDate(r.priceDate) : 'no price'}</td>
              </tr>
            ))}
            {cash !== null && (
              <tr>
                <td>Cash</td>
                <td /><td />
                <td className="num">{plain(cash, digits)}</td>
                <td className="num">{plain(cash, digits)}</td>
                <td /><td /><td />
              </tr>
            )}
          </tbody>
          <tfoot>
            <tr>
              <th scope="row">Total</th>
              <td /><td />
              <td className="num">{plain(marketValue, digits)}</td>
              <td className="num">{plain(bookValue, digits)}</td>
              <GainCell gain={total} digits={digits} />
              <GainCell gain={day} digits={digits} />
              <td />
            </tr>
          </tfoot>
        </table>
      </div>
      {incomplete && (
        <p className="muted">
          Holdings with no price, no trades or no earlier price are left out of the totals that need them.
        </p>
      )}
    </>
  );
}

// ---- page -------------------------------------------------------------------------------------------------------

export default function HoldingsPage() {
  const { portfolios, error: portfoliosError, entries, childrenOf, selected } = usePortfolios();
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [asOf, setAsOf] = useState(today);
  const [holdings, setHoldings] = useState<Holding[] | null>(null);
  const [showCash, setShowCash] = useState(false);
  /** cash balance per currency on the as-of date, added up over the portfolios; null until loaded */
  const [cash, setCash] = useState<Map<string, number> | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.listCurrencies().then(setCurrencies).catch(() => { /* values are still shown, to 2 decimals */ });
  }, []);

  const selectedId = selected?.id;
  const leafIds = useMemo(
    () => (selectedId === undefined ? [] : leafIdsUnder(selectedId, childrenOf)),
    [selectedId, childrenOf],
  );

  // reloaded when the portfolio or the date changes
  useEffect(() => {
    setHoldings(null);
    if (!asOf || leafIds.length === 0) return;
    let stale = false;
    setError(null);
    Promise.all(leafIds.map((id) => api.listHoldings(id, asOf)))
      .then((loaded) => { if (!stale) setHoldings(loaded.flat()); })
      .catch((err) => {
        if (!stale) setError(err instanceof Error ? err.message : 'Could not load holdings.');
      });
    return () => { stale = true; };
  }, [leafIds, asOf]);

  // the cash balances, loaded when asked for and reloaded when the portfolio or the date changes
  useEffect(() => {
    setCash(null);
    if (!showCash || !asOf || leafIds.length === 0) return;
    let stale = false;
    Promise.all(leafIds.map((id) => api.getCashBalances(id, asOf)))
      .then((loaded) => {
        if (stale) return;
        const totals = new Map<string, number>();
        for (const b of loaded.flatMap((s) => s.balances)) totals.set(b.currency, (totals.get(b.currency) ?? 0) + b.amount);
        setCash(totals);
      })
      .catch((err) => {
        if (!stale) setError(err instanceof Error ? err.message : 'Could not load cash balances.');
      });
    return () => { stale = true; };
  }, [leafIds, asOf, showCash]);

  // holdings grouped by currency, in order of currency code; a currency with only cash gets a group too
  const groups = useMemo(() => {
    const byCurrency = new Map<string, Row[]>();
    for (const r of toRows(holdings ?? [])) byCurrency.set(r.currency, [...(byCurrency.get(r.currency) ?? []), r]);
    if (holdings !== null && showCash && cash !== null) {
      for (const [code, amount] of cash) if (amount !== 0 && !byCurrency.has(code)) byCurrency.set(code, []);
    }
    return [...byCurrency.entries()].sort(([a], [b]) => a.localeCompare(b));
  }, [holdings, cash, showCash]);

  const currencyOf = (code: string) => currencies.find((c) => c.code === code);

  return (
    <main className="page">
      <h1>Holdings</h1>
      <FormError message={error ?? portfoliosError} />

      {portfolios !== null && entries.length === 0 && (
        <p className="muted">
          You have no portfolios yet. <Link to="/portfolios">Create one</Link> first.
        </p>
      )}

      {entries.length > 0 && (
        <div className="toolbar">
          <div className="field">
            <label htmlFor="as-of">As of</label>
            <div className="inline">
              <input id="as-of" type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} />
              <button type="button" className="icon-btn" title="Previous Day" aria-label="Previous Day"
                      disabled={!asOf} onClick={() => setAsOf(addDays(asOf, -1))}>
                <Chevron direction="left" />
              </button>
              <button type="button" className="icon-btn" title="Next Day" aria-label="Next Day"
                      disabled={!asOf || asOf >= today()} onClick={() => setAsOf(addDays(asOf, 1))}>
                <Chevron direction="right" />
              </button>
            </div>
            <label className="check">
              <input type="checkbox" checked={showCash} onChange={(e) => setShowCash(e.target.checked)} />
              Show Cash Balance
            </label>
          </div>
        </div>
      )}

      {selected && (
        <section>
          {!error && asOf && (holdings === null || (showCash && cash === null)) && <p className="muted">Loading…</p>}
          {holdings !== null && (!showCash || cash !== null) && groups.length === 0 && (
            <p className="muted">No holdings on {localeDate(asOf)}.</p>
          )}
          {groups.map(([code, rows]) => {
            const currency = currencyOf(code);
            return (
              <section key={code} aria-label={code || 'No currency'}>
                <h3>
                  {code || 'No currency'}
                  {currency && <span className="muted"> — {currency.name}</span>}
                </h3>
                <HoldingsTable rows={rows} digits={currency?.minorUnits ?? 2}
                               cash={showCash && cash !== null ? (cash.get(code) ?? 0) : null} />
              </section>
            );
          })}
        </section>
      )}
    </main>
  );
}
