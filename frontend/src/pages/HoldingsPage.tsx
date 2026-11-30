import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, type Holding, type Portfolio } from '../api';
import { Card, FormError } from '../components/ui';

interface PortfolioHoldings {
  portfolio: Portfolio;
  holdings: Holding[];
}

function qty(n: number): string {
  return n.toLocaleString(undefined, { maximumFractionDigits: 6 });
}

/** Names of a portfolio and its ancestors, e.g. "Pensions / SIPP". */
function pathName(p: Portfolio, all: Portfolio[]): string {
  const names = [p.name];
  for (let cur: Portfolio | undefined = p; cur?.parentId != null; ) {
    cur = all.find((x) => x.id === cur!.parentId);
    if (cur) names.unshift(cur.name);
  }
  return names.join(' / ');
}

export default function HoldingsPage() {
  const [data, setData] = useState<PortfolioHoldings[] | null>(null);
  const [allPortfolios, setAllPortfolios] = useState<Portfolio[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [showClosed, setShowClosed] = useState(false);

  useEffect(() => {
    let stale = false;
    (async () => {
      try {
        const portfolios = await api.listPortfolios();
        // holdings live in portfolios that have no sub-portfolios
        const leaves = portfolios.filter((p) => !portfolios.some((q) => q.parentId === p.id));
        const loaded = await Promise.all(
          leaves.map(async (portfolio) => ({ portfolio, holdings: await api.listHoldings(portfolio.id) })),
        );
        if (stale) return;
        setAllPortfolios(portfolios);
        setData(loaded.sort((a, b) => pathName(a.portfolio, portfolios).localeCompare(pathName(b.portfolio, portfolios))));
      } catch (err) {
        if (!stale) setError(err instanceof Error ? err.message : 'Could not load holdings.');
      }
    })();
    return () => { stale = true; };
  }, []);

  const visible = (h: Holding) => showClosed || h.toDate === null;
  const closedCount = data?.reduce((n, d) => n + d.holdings.filter((h) => h.toDate !== null).length, 0) ?? 0;

  return (
    <Card title="Holdings" subtitle="What each of your portfolios holds." wide>
      <FormError message={error} />
      {!error && data === null && <p className="muted">Loading…</p>}
      {data && data.length === 0 && (
        <p className="muted">You have no portfolios yet. <Link to="/portfolios">Create one</Link> first.</p>
      )}

      {data && data.length > 0 && (
        <label className="check">
          <input type="checkbox" checked={showClosed} onChange={(e) => setShowClosed(e.target.checked)} />
          Show closed holdings{closedCount > 0 ? ` (${closedCount})` : ''}
        </label>
      )}

      {data?.map(({ portfolio, holdings }) => {
        const rows = holdings.filter(visible);
        return (
          <section key={portfolio.id}>
            <h2>
              {pathName(portfolio, allPortfolios)}
              {!portfolio.active && <span className="badge">Inactive</span>}{' '}
              <Link to={`/portfolios/${portfolio.id}`} className="muted">Manage</Link>
            </h2>
            {rows.length === 0 ? (
              <p className="muted">No {showClosed ? '' : 'current '}holdings.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>Security</th><th>Symbol</th><th>Currency</th><th>From</th>
                    {showClosed && <th>To</th>}
                    <th className="num">Quantity</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((h) => (
                    <tr key={h.id}>
                      <td>{h.securityName}</td>
                      <td>{h.symbol ?? '—'}</td>
                      <td>{h.currency ?? '—'}</td>
                      <td>{h.fromDate}</td>
                      {showClosed && <td>{h.toDate ?? 'Current'}</td>}
                      <td className="num">{qty(h.quantity)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        );
      })}

      <Link className="btn secondary" to="/home">Back</Link>
    </Card>
  );
}
