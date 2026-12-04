import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, type Currency, type Holding, type Portfolio } from '../api';
import { FormError } from '../components/ui';

const SELECTED_KEY = 'selectedPortfolioId';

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

// ---- portfolios -------------------------------------------------------------------------------------------------

interface Entry {
  portfolio: Portfolio;
  depth: number;
}

/** The portfolios depth first, by name within each parent (a portfolio whose parent is missing counts as top level). */
function hierarchy(portfolios: Portfolio[]) {
  const ids = new Set(portfolios.map((p) => p.id));
  const childrenOf = new Map<number, Portfolio[]>();
  for (const p of [...portfolios].sort((a, b) => a.name.localeCompare(b.name))) {
    const key = p.parentId !== null && ids.has(p.parentId) ? p.parentId : 0;
    childrenOf.set(key, [...(childrenOf.get(key) ?? []), p]);
  }
  const entries: Entry[] = [];
  const walk = (parentId: number, depth: number) => {
    for (const p of childrenOf.get(parentId) ?? []) {
      entries.push({ portfolio: p, depth });
      walk(p.id, depth + 1);
    }
  };
  walk(0, 0);
  return { entries, childrenOf };
}

/** Ids of the portfolios that hold securities (those with no sub-portfolios) at or beneath this one. */
function leafIdsUnder(id: number, childrenOf: Map<number, Portfolio[]>): number[] {
  const kids = childrenOf.get(id);
  return kids ? kids.flatMap((k) => leafIdsUnder(k.id, childrenOf)) : [id];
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

function HoldingsTable({ rows, digits }: { rows: Row[]; digits: number }) {
  const sorted = useMemo(() => [...rows].sort((a, b) => a.name.localeCompare(b.name)), [rows]);
  const marketValue = sumKnown(sorted.map((r) => r.marketValue));
  const bookValue = sumKnown(sorted.map((r) => r.bookValue));
  const total = sumGains(sorted.map(totalGain));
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
                <td className="nowrap">{r.priceDate ?? 'no price'}</td>
              </tr>
            ))}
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

export default function PortfoliosPage() {
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [selectedId, setSelectedId] = useState<number | null>(() => {
    const saved = Number(localStorage.getItem(SELECTED_KEY));
    return saved > 0 ? saved : null;
  });
  const [asOf, setAsOf] = useState(today);
  const [holdings, setHoldings] = useState<Holding[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.listPortfolios().then(setPortfolios).catch((err) =>
      setError(err instanceof Error ? err.message : 'Could not load portfolios.'));
    api.listCurrencies().then(setCurrencies).catch(() => { /* values are still shown, to 2 decimals */ });
  }, []);

  const { entries, childrenOf } = useMemo(() => hierarchy(portfolios ?? []), [portfolios]);
  const selected = entries.find((e) => e.portfolio.id === selectedId)?.portfolio ?? entries[0]?.portfolio;
  const leafIds = useMemo(
    () => (selected ? leafIdsUnder(selected.id, childrenOf) : []),
    [selected, childrenOf],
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

  function select(id: number) {
    setSelectedId(id);
    localStorage.setItem(SELECTED_KEY, String(id));
  }

  // holdings grouped by currency, in order of currency code
  const groups = useMemo(() => {
    const byCurrency = new Map<string, Row[]>();
    for (const r of toRows(holdings ?? [])) byCurrency.set(r.currency, [...(byCurrency.get(r.currency) ?? []), r]);
    return [...byCurrency.entries()].sort(([a], [b]) => a.localeCompare(b));
  }, [holdings]);

  const currencyOf = (code: string) => currencies.find((c) => c.code === code);

  return (
    <main className="page">
      <h1>Portfolios</h1>
      <FormError message={error} />

      {portfolios !== null && entries.length === 0 && (
        <p className="muted">
          You have no portfolios yet. <Link to="/portfolios/manage">Create one</Link> first.
        </p>
      )}

      {entries.length > 0 && (
        <div className="toolbar">
          <div className="field">
            <label htmlFor="portfolio">Portfolio</label>
            <div className="inline">
              <select id="portfolio" value={selected?.id ?? ''} onChange={(e) => select(Number(e.target.value))}>
                {entries.map(({ portfolio, depth }) => (
                  <option key={portfolio.id} value={portfolio.id}>
                    {'    '.repeat(depth)}{portfolio.name}{portfolio.active ? '' : ' (inactive)'}
                  </option>
                ))}
              </select>
              <Link to="/portfolios/manage" className="icon-link" title="Manage Portfolios" aria-label="Manage Portfolios">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
                     strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <path d="M12 20h9" />
                  <path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z" />
                </svg>
              </Link>
            </div>
          </div>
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
          </div>
        </div>
      )}

      {selected && (
        <section>
          <h2>Holdings</h2>
          {!error && asOf && holdings === null && <p className="muted">Loading…</p>}
          {holdings !== null && groups.length === 0 && <p className="muted">No holdings on {asOf}.</p>}
          {groups.map(([code, rows]) => {
            const currency = currencyOf(code);
            return (
              <section key={code} aria-label={code || 'No currency'}>
                <h3>
                  {code || 'No currency'}
                  {currency && <span className="muted"> — {currency.name}</span>}
                </h3>
                <HoldingsTable rows={rows} digits={currency?.minorUnits ?? 2} />
              </section>
            );
          })}
        </section>
      )}
    </main>
  );
}
