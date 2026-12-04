import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, type Currency, type Holding, type Portfolio } from '../api';
import { Card, FormError } from '../components/ui';

/** Today's date in the browser's time zone, as yyyy-mm-dd. */
function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

function qty(n: number): string {
  return n.toLocaleString(undefined, { maximumFractionDigits: 6 });
}

/** Book and market value of some holdings in one currency. */
interface Total {
  book: number;
  market: number;
  /** some holdings were left out of market value (no price) or book value (no trades) */
  incomplete: boolean;
}

/** Totals by currency code ('' if a holding has none). */
type Totals = Map<string, Total>;

function add(totals: Totals, currency: string, book: number | null, market: number | null, incomplete = false) {
  const t = totals.get(currency) ?? { book: 0, market: 0, incomplete: false };
  t.book += book ?? 0;
  t.market += market ?? 0;
  t.incomplete = t.incomplete || incomplete || book === null || market === null;
  totals.set(currency, t);
}

function totalOfHoldings(holdings: Holding[]): Totals {
  const totals: Totals = new Map();
  for (const h of holdings) add(totals, h.currency ?? '', h.bookValue, h.marketValue);
  return totals;
}

export default function HoldingsPage() {
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  // holdings in force on the chosen date, for the portfolios that have no sub-portfolios
  const [holdingsOf, setHoldingsOf] = useState<Map<number, Holding[]> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [asOf, setAsOf] = useState(today);

  useEffect(() => {
    api.listPortfolios().then(setPortfolios).catch((err) =>
      setError(err instanceof Error ? err.message : 'Could not load portfolios.'));
    api.listCurrencies().then(setCurrencies).catch(() => { /* values are still shown, to 2 decimals */ });
  }, []);

  /** Sub-portfolios by parent id (key 0 for the top level), by name. */
  const childrenOf = useMemo(() => {
    const map = new Map<number, Portfolio[]>();
    for (const p of [...(portfolios ?? [])].sort((a, b) => a.name.localeCompare(b.name))) {
      const key = p.parentId ?? 0;
      map.set(key, [...(map.get(key) ?? []), p]);
    }
    return map;
  }, [portfolios]);

  // holdings live in portfolios that have no sub-portfolios
  const leaves = useMemo(() => (portfolios ?? []).filter((p) => !childrenOf.has(p.id)), [portfolios, childrenOf]);

  // reloaded whenever the date changes
  useEffect(() => {
    if (portfolios === null || !asOf) return;
    let stale = false;
    setError(null);
    Promise.all(leaves.map(async (p) => [p.id, await api.listHoldings(p.id, asOf)] as const))
      .then((loaded) => { if (!stale) setHoldingsOf(new Map(loaded)); })
      .catch((err) => {
        if (!stale) setError(err instanceof Error ? err.message : 'Could not load holdings.');
      });
    return () => { stale = true; };
  }, [portfolios, leaves, asOf]);

  /** Totals for every portfolio: a leaf from its own holdings, a parent as the sum of its children, recursively. */
  const totalsOf = useMemo(() => {
    const result = new Map<number, Totals>();
    if (!holdingsOf) return result;
    const compute = (p: Portfolio): Totals => {
      const kids = childrenOf.get(p.id);
      let totals: Totals;
      if (!kids) {
        totals = totalOfHoldings(holdingsOf.get(p.id) ?? []);
      } else {
        totals = new Map();
        for (const kid of kids) {
          for (const [currency, t] of compute(kid)) add(totals, currency, t.book, t.market, t.incomplete);
        }
      }
      result.set(p.id, totals);
      return totals;
    };
    (childrenOf.get(0) ?? []).forEach(compute);
    return result;
  }, [holdingsOf, childrenOf]);

  /** An amount to the currency's minor units (2 for GBP, 0 for JPY), or a dash if unknown. */
  function money(n: number | null, code: string | null): string {
    if (n === null) return '—';
    const d = currencies.find((c) => c.code === code)?.minorUnits ?? 2;
    return n.toLocaleString(undefined, { minimumFractionDigits: d, maximumFractionDigits: d });
  }

  function renderPortfolio(p: Portfolio, depth: number) {
    const kids = childrenOf.get(p.id);
    const holdings = holdingsOf?.get(p.id) ?? [];
    const totals = totalsOf.get(p.id);
    const Heading = depth === 0 ? 'h2' : 'h3';
    const entries = totals ? [...totals.entries()].sort(([a], [b]) => a.localeCompare(b)) : [];
    const incomplete = entries.some(([, t]) => t.incomplete);

    return (
      <section key={p.id} className={depth > 0 ? 'subportfolio' : undefined}>
        <Heading>
          {p.name}
          {!p.active && <span className="badge">Inactive</span>}{' '}
          {!kids && <Link to={`/portfolios/${p.id}`} className="muted">Manage</Link>}
        </Heading>

        {entries.length === 0 ? (
          <p className="muted">No holdings on {asOf}.</p>
        ) : (
          <>
            <table className="totals">
              <thead>
                <tr>
                  <th>{kids ? 'Total of sub-portfolios' : 'Total'}</th>
                  <th className="num">Book value</th>
                  <th className="num">Market value</th>
                </tr>
              </thead>
              <tbody>
                {entries.map(([currency, t]) => (
                  <tr key={currency}>
                    <td>{currency || '—'}</td>
                    <td className="num"><strong>{money(t.book, currency)}</strong></td>
                    <td className="num"><strong>{money(t.market, currency)}</strong></td>
                  </tr>
                ))}
              </tbody>
            </table>
            {incomplete && (
              <p className="muted">
                Holdings with no price or no trades are left out of the value they lack, so these totals may be
                understated.
              </p>
            )}
          </>
        )}

        {!kids && holdings.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Security</th><th>Symbol</th><th>Currency</th>
                <th className="num">Quantity</th>
                <th className="num">Average price</th>
                <th className="num">Book value</th>
                <th className="num">Market value</th>
              </tr>
            </thead>
            <tbody>
              {holdings.map((h) => (
                <tr key={h.id}>
                  <td>{h.securityName}</td>
                  <td>{h.symbol ?? '—'}</td>
                  <td>{h.currency ?? '—'}</td>
                  <td className="num">{qty(h.quantity)}</td>
                  <td className="num">{h.averagePrice === null ? '—' : h.averagePrice.toLocaleString(undefined, { maximumFractionDigits: 6 })}</td>
                  <td className="num">{money(h.bookValue, h.currency)}</td>
                  <td className="num">
                    {money(h.marketValue, h.currency)}
                    {h.marketValue === null && <div className="muted">no price</div>}
                    {/* the latest price can be from an earlier day (weekend, holiday, or data not loaded) */}
                    {h.priceDate !== null && h.priceDate !== asOf && (
                      <div className="muted">price of {h.priceDate}</div>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}

        {kids?.map((kid) => renderPortfolio(kid, depth + 1))}
      </section>
    );
  }

  const roots = childrenOf.get(0) ?? [];

  return (
    <Card title="Holdings" subtitle="What each of your portfolios holds, with its value." wide>
      <FormError message={error} />
      {!error && portfolios !== null && holdingsOf === null && leaves.length > 0 && <p className="muted">Loading…</p>}
      {portfolios && roots.length === 0 && (
        <p className="muted">You have no portfolios yet. <Link to="/portfolios">Create one</Link> first.</p>
      )}

      {roots.length > 0 && (
        <>
          <label htmlFor="holdings-as-of">As of</label>
          <input id="holdings-as-of" type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} />
          <p className="muted">
            Market value is the quantity held on this date times the latest closing price on or before it. Book value
            is the cost of what is held, by the average cost method. A portfolio with sub-portfolios shows their
            totals added together. Totals are kept by currency, since amounts in different currencies cannot be added.
          </p>
        </>
      )}

      {holdingsOf && roots.map((p) => renderPortfolio(p, 0))}

      <Link className="btn secondary" to="/home">Back</Link>
    </Card>
  );
}
