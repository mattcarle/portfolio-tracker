import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { api, type Security, type SecurityResult } from '../api';
import { Card, Field, FormError, SubmitButton } from '../components/ui';
import { localeDate } from '../dates';

export default function SecurityLookupPage() {
  const [query, setQuery] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [results, setResults] = useState<SecurityResult[] | null>(null);

  const [watchlist, setWatchlist] = useState<Security[] | null>(null);
  const [watchlistError, setWatchlistError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);

  const loadWatchlist = useCallback(async () => {
    try {
      setWatchlist(await api.listSecurities());
      setWatchlistError(null);
    } catch (err) {
      setWatchlistError(err instanceof Error ? err.message : 'Could not load the watchlist.');
    }
  }, []);

  useEffect(() => {
    void loadWatchlist();
  }, [loadWatchlist]);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const q = query.trim();
    if (!q) return;
    setBusy(true);
    setError(null);
    try {
      setResults(await api.searchSecurities(q));
    } catch (err) {
      setResults(null);
      setError(err instanceof Error ? err.message : 'Search failed.');
    } finally {
      setBusy(false);
    }
  }

  async function addToWatchlist(r: SecurityResult) {
    setAdding(true);
    setError(null);
    try {
      const created = await api.createSecurity({
        name: r.name,
        type: r.securityType,
        currency: r.currency,
        exchange: r.exchange,
        priceDivisor: r.priceDivisor,
        identifiers: r.identifiers,
      });
      setResults((prev) =>
        prev && prev.map((x) => (x.identifiers.symbol === r.identifiers.symbol ? { ...x, watchlistId: created.id } : x)));
      setWatchlist((prev) => (prev ? [...prev, created].sort((a, b) => a.name.localeCompare(b.name)) : prev));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not add to the watchlist.');
      void loadWatchlist();
    } finally {
      setAdding(false);
    }
  }

  return (
    <div className="stack has-wider">
      <Card title="Security Lookup" subtitle="Search by name, symbol, ISIN, SEDOL or CUSIP." wide as="section">
        <form onSubmit={onSubmit}>
          <Field label="Name or identifier" id="q" value={query} onChange={setQuery} maxLength={100} autoFocus />
          <SubmitButton busy={busy}>Search</SubmitButton>
        </form>
        <FormError message={error} />

        {results && results.length === 0 && <p className="muted">No matching securities found.</p>}
        {results && results.length > 0 && (
          <table>
            <thead>
              <tr>
                <th aria-label="Add to watchlist" />
                <th>Name</th><th>Symbol</th><th>ISIN</th><th>SEDOL</th><th>CUSIP</th><th>Type</th><th>Currency</th>
                <th>Watchlist</th>
              </tr>
            </thead>
            <tbody>
              {results.map((r) => {
                const onWatchlist = r.watchlistId !== null;
                return (
                  <tr key={r.identifiers.symbol}>
                    <td>
                      <button
                        type="button"
                        className="icon-btn"
                        title="Add to Watchlist"
                        aria-label={`Add ${r.name} to Watchlist`}
                        disabled={onWatchlist || adding}
                        onClick={() => void addToWatchlist(r)}
                      >
                        +
                      </button>
                    </td>
                    <td>{r.name}{r.exchange && <div className="muted">{r.exchange}</div>}</td>
                    <td>{r.identifiers.symbol}</td>
                    <td>{r.identifiers.isin ?? '—'}</td>
                    <td>{r.identifiers.sedol ?? '—'}</td>
                    <td>{r.identifiers.cusip ?? '—'}</td>
                    <td>{r.type ?? '—'}</td>
                    <td>{r.currency ?? '—'}{r.priceDivisor === 100 && <div className="muted">quoted in minor units</div>}</td>
                    <td className="tick">{onWatchlist && <span title="On watchlist" aria-label="On watchlist">✓</span>}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </Card>

      <Card title="Watchlist" subtitle="Securities you are tracking." wider as="section">
        <FormError message={watchlistError} />
        {watchlist === null && !watchlistError && <p className="muted">Loading…</p>}
        {watchlist && watchlist.length === 0 && <p className="muted">No securities on the watchlist yet.</p>}
        {watchlist && watchlist.length > 0 && (
          <div className="table-scroll">
          <table>
            <thead>
              <tr><th>Name</th><th>Symbol</th><th>ISIN</th><th>SEDOL</th><th>CUSIP</th><th>Type</th><th>Currency</th>
                <th>Prices From</th><th>Prices To</th><th className="num">Yahoo</th><th className="num">FT</th><th className="num">Total</th></tr>
            </thead>
            <tbody>
              {watchlist.map((s) => (
                <tr key={s.id}>
                  <td>{s.name}{s.exchange && <div className="muted">{s.exchange}</div>}</td>
                  <td>{s.identifiers.symbol ?? '—'}</td>
                  <td>{s.identifiers.isin ?? '—'}</td>
                  <td>{s.identifiers.sedol ?? '—'}</td>
                  <td>{s.identifiers.cusip ?? '—'}</td>
                  <td>{s.type}</td>
                  <td>{s.currency ?? '—'}{s.priceDivisor === 100 && <div className="muted">quoted in minor units</div>}</td>
                  <td>{s.prices.fromDate ? localeDate(s.prices.fromDate) : '—'}</td>
                  <td>{s.prices.toDate ? localeDate(s.prices.toDate) : '—'}</td>
                  <td className="num">{s.prices.yahooCount.toLocaleString()}</td>
                  <td className="num">{s.prices.ftCount.toLocaleString()}</td>
                  <td className="num">{s.prices.totalCount.toLocaleString()}</td>
                </tr>
              ))}
            </tbody>
          </table>
          </div>
        )}
      </Card>
    </div>
  );
}
