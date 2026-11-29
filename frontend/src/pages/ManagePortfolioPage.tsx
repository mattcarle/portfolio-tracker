import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api, type Holding, type Portfolio } from '../api';
import { Card, FormError } from '../components/ui';

export default function ManagePortfolioPage() {
  const { id } = useParams();
  const portfolioId = Number(id);
  const [portfolio, setPortfolio] = useState<Portfolio | null>(null);
  const [holdings, setHoldings] = useState<Holding[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!Number.isInteger(portfolioId)) {
      setError('Portfolio not found.');
      return;
    }
    setPortfolio(null);
    setHoldings(null);
    setError(null);
    Promise.all([api.getPortfolio(portfolioId), api.listHoldings(portfolioId)])
      .then(([p, h]) => {
        setPortfolio(p);
        setHoldings(h);
      })
      .catch((err) => setError(err instanceof Error ? err.message : 'Could not load the portfolio.'));
  }, [portfolioId]);

  return (
    <Card title={portfolio?.name ?? 'Manage Portfolio'}
          subtitle={portfolio?.providerName ?? undefined} wide>
      <FormError message={error} />
      {!error && holdings === null && <p className="muted">Loading…</p>}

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

      <Link className="btn secondary" to="/portfolios">Back to portfolios</Link>
    </Card>
  );
}
