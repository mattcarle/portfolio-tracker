import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, type SecurityResult } from '../api';
import { Card, Field, FormError, SubmitButton } from '../components/ui';

export default function SecurityLookupPage() {
  const [query, setQuery] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [results, setResults] = useState<SecurityResult[] | null>(null);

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

  return (
    <Card title="Security Lookup" subtitle="Search by name, symbol, ISIN, SEDOL or CUSIP." wide>
      <form onSubmit={onSubmit}>
        <Field label="Name or identifier" id="q" value={query} onChange={setQuery} maxLength={100} autoFocus />
        <SubmitButton busy={busy}>Search</SubmitButton>
      </form>
      <FormError message={error} />

      {results && results.length === 0 && <p className="muted">No matching securities found.</p>}
      {results && results.length > 0 && (
        <table>
          <thead>
            <tr><th>Name</th><th>Symbol</th><th>ISIN</th><th>SEDOL</th><th>CUSIP</th><th>Type</th><th>Currency</th></tr>
          </thead>
          <tbody>
            {results.map((r) => (
              <tr key={`${r.identifiers.symbol}`}>
                <td>{r.name}{r.exchange && <div className="muted">{r.exchange}</div>}</td>
                <td>{r.identifiers.symbol}</td>
                <td>{r.identifiers.isin ?? '—'}</td>
                <td>{r.identifiers.sedol ?? '—'}</td>
                <td>{r.identifiers.cusip ?? '—'}</td>
                <td>{r.type ?? '—'}</td>
                <td>{r.currency ?? '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <Link className="btn secondary" to="/home">Back</Link>
    </Card>
  );
}
