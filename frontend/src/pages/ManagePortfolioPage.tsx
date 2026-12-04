import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api, type CashSummary, type Holding, type Portfolio } from '../api';
import { Card, FormError } from '../components/ui';

function money(n: number): string {
  return n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 4 });
}

export default function ManagePortfolioPage() {
  const { id } = useParams();
  const portfolioId = Number(id);
  const [portfolio, setPortfolio] = useState<Portfolio | null>(null);
  const [holdings, setHoldings] = useState<Holding[] | null>(null);
  const [cash, setCash] = useState<CashSummary | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!Number.isInteger(portfolioId)) {
      setError('Portfolio not found.');
      return;
    }
    setPortfolio(null);
    setHoldings(null);
    setCash(null);
    setError(null);
    Promise.all([api.getPortfolio(portfolioId), api.listHoldings(portfolioId), api.getCash(portfolioId)])
      .then(([p, h, c]) => {
        setPortfolio(p);
        setHoldings(h);
        setCash(c);
      })
      .catch((err) => setError(err instanceof Error ? err.message : 'Could not load the portfolio.'));
  }, [portfolioId]);

  return (
    <Card title={portfolio?.name ?? 'Manage Portfolio'}
          subtitle={portfolio?.providerName ?? undefined} wide>
      <FormError message={error} />
      {!error && holdings === null && <p className="muted">Loading…</p>}

      {portfolio && (
        <p className="tree-actions">
          <Link className="link-btn" to={`/portfolios/${portfolio.id}/cash`}>Deposit/Withdraw Cash</Link>
          <Link className="link-btn" to={`/portfolios/${portfolio.id}/trades`}>Trade</Link>
        </p>
      )}

      {cash && (
        <section>
          <h2>Cash balances</h2>
          {cash.balances.length === 0 ? (
            <p className="muted">No cash recorded for this portfolio yet.</p>
          ) : (
            <table>
              <thead>
                <tr><th>Currency</th><th className="num">Balance</th><th>As of</th></tr>
              </thead>
              <tbody>
                {cash.balances.map((b) => (
                  <tr key={b.currency}>
                    <td>{b.currency}</td>
                    <td className="num"><strong>{money(b.amount)}</strong></td>
                    <td>{b.asOfDate}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      )}

      {holdings && (
        <section>
          <h2>Holdings</h2>
          {holdings.length === 0 ? (
            <p className="muted">This portfolio has no holdings.</p>
          ) : (
            <table>
              <thead>
                <tr><th>Security</th><th>Symbol</th><th>Currency</th><th>From</th><th>To</th><th className="num">Quantity</th></tr>
              </thead>
              <tbody>
                {holdings.map((h) => (
                  <tr key={h.id}>
                    <td>{h.securityName}</td>
                    <td>{h.symbol ?? '—'}</td>
                    <td>{h.currency ?? '—'}</td>
                    <td>{h.fromDate}</td>
                    <td>{h.toDate ?? 'Current'}</td>
                    <td className="num">{h.quantity.toLocaleString(undefined, { maximumFractionDigits: 6 })}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      )}

      <Link className="btn secondary" to="/portfolios/manage">Back to portfolios</Link>
    </Card>
  );
}
