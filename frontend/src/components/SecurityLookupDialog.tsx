import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api, type Security, type SecurityResult } from '../api';
import { FormError } from './ui';

/**
 * A modal security lookup, as on the Security Lookup page: search by name or identifier, then pick a result.
 * A result that is not on the watchlist yet is added to it first. onPick gets the id of the chosen security and,
 * if it was just added, the new security; onClose is called for Escape, the Close button or a click outside.
 */
export default function SecurityLookupDialog({ onPick, onClose }: {
  onPick: (securityId: number, created?: Security) => void;
  onClose: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const [query, setQuery] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [results, setResults] = useState<SecurityResult[] | null>(null);

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal();
  }, []);

  async function onSearch(e: FormEvent) {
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

  async function pick(r: SecurityResult) {
    if (r.watchlistId !== null) return onPick(r.watchlistId);
    setBusy(true);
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
      onPick(created.id, created);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not add to the watchlist.');
      setBusy(false);
    }
  }

  return (
    <dialog
      ref={ref}
      className="confirm-dialog lookup-dialog"
      aria-labelledby="lookup-dialog-title"
      onCancel={(e) => { e.preventDefault(); onClose(); }}
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="confirm-body">
        <h2 id="lookup-dialog-title">Security Lookup</h2>
        <p className="muted">Search by name, symbol, ISIN, SEDOL or CUSIP. A security not yet on your watchlist is added to it.</p>
        <form onSubmit={onSearch} className="inline-actions">
          <input id="lookup-q" aria-label="Name or identifier" value={query} maxLength={100} autoFocus
                 placeholder="Name or identifier" style={{ flex: '1 1 14rem' }}
                 onChange={(e) => setQuery(e.target.value)} />
          <button className="btn form-submit" type="submit" disabled={busy}>{busy ? 'Please wait…' : 'Search'}</button>
        </form>
        <FormError message={error} />

        {results && results.length === 0 && <p className="muted">No matching securities found.</p>}
        {results && results.length > 0 && (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th aria-label="Select" />
                  <th>Name</th><th>Symbol</th><th>ISIN</th><th>SEDOL</th><th>CUSIP</th><th>Type</th><th>Currency</th>
                  <th>Watchlist</th>
                </tr>
              </thead>
              <tbody>
                {results.map((r) => (
                  <tr key={r.identifiers.symbol}>
                    <td>
                      <button type="button" className="btn secondary" disabled={busy} onClick={() => void pick(r)}
                              title={r.watchlistId === null ? 'Add to the watchlist and use' : 'Use this security'}
                              aria-label={`Use ${r.name}`}>
                        Use
                      </button>
                    </td>
                    <td>{r.name}{r.exchange && <div className="muted">{r.exchange}</div>}</td>
                    <td>{r.identifiers.symbol}</td>
                    <td>{r.identifiers.isin ?? '—'}</td>
                    <td>{r.identifiers.sedol ?? '—'}</td>
                    <td>{r.identifiers.cusip ?? '—'}</td>
                    <td>{r.type ?? '—'}</td>
                    <td>{r.currency ?? '—'}{r.priceDivisor === 100 && <div className="muted">quoted in minor units</div>}</td>
                    <td className="tick">{r.watchlistId !== null && <span title="On watchlist" aria-label="On watchlist">✓</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="confirm-actions">
          <button type="button" className="btn secondary" onClick={onClose}>Close</button>
        </div>
      </div>
    </dialog>
  );
}
