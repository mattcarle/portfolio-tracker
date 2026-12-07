import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api, type SecurityResult } from '../api';
import { FormError } from './ui';

/**
 * "Find on Yahoo": a modal search of Yahoo Finance for a security found at FT (a stock has no ISIN to look it up
 * by), so that its symbol and prices come from there too. The search starts with the security's name. Choosing a
 * result gives it to onChoose; Skip tracks the security without a Yahoo symbol (onChoose with null); onClose
 * (Escape, Cancel or a click outside) abandons tracking it.
 */
export default function YahooMatchDialog({ name, onChoose, onClose }: {
  name: string;
  onChoose: (result: SecurityResult | null) => void;
  onClose: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const [query, setQuery] = useState(name);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [results, setResults] = useState<SecurityResult[] | null>(null);

  async function search(q: string) {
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

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal();
    void search(name);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function onSearch(e: FormEvent) {
    e.preventDefault();
    if (query.trim()) void search(query.trim());
  }

  return (
    <dialog
      ref={ref}
      className="confirm-dialog lookup-dialog"
      aria-labelledby="yahoo-dialog-title"
      onCancel={(e) => { e.preventDefault(); onClose(); }}
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="confirm-body">
        <h2 id="yahoo-dialog-title">Find on Yahoo</h2>
        <p className="muted">
          Choose the listing of <strong>{name}</strong> at Yahoo Finance to fetch its prices from there as well as FT.
          Pick the one in the right currency.
        </p>
        <form onSubmit={onSearch} className="inline-actions">
          <input aria-label="Name, symbol or ISIN" value={query} maxLength={100} placeholder="Name, symbol or ISIN"
                 style={{ flex: '1 1 14rem' }} onChange={(e) => setQuery(e.target.value)} />
          <button className="btn form-submit" type="submit" disabled={busy}>{busy ? 'Please wait…' : 'Search'}</button>
        </form>
        <FormError message={error} />

        {results && results.length === 0 && <p className="muted">Nothing found at Yahoo Finance.</p>}
        {results && results.length > 0 && (
          <div className="table-scroll">
            <table>
              <thead>
                <tr><th aria-label="Select" /><th>Name</th><th>Symbol</th><th>Type</th><th>Currency</th></tr>
              </thead>
              <tbody>
                {results.map((r) => (
                  <tr key={r.identifiers.symbol}>
                    <td>
                      <button type="button" className="btn secondary" disabled={busy} onClick={() => onChoose(r)}
                              aria-label={`Use ${r.identifiers.symbol}`}>
                        Use
                      </button>
                    </td>
                    <td>{r.name}{r.exchange && <div className="muted">{r.exchange}</div>}</td>
                    <td>{r.identifiers.symbol}</td>
                    <td>{r.type ?? '—'}</td>
                    <td>{r.currency ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="confirm-actions">
          <button type="button" className="btn secondary" disabled={busy} onClick={onClose}>Cancel</button>
          <button type="button" className="btn secondary" disabled={busy} onClick={() => onChoose(null)}>
            Skip (no Yahoo prices)
          </button>
        </div>
      </div>
    </dialog>
  );
}
