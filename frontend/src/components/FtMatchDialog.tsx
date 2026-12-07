import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api, type FtQuote } from '../api';
import type { FtChoice } from '../lookup';
import { FormError } from './ui';

export type { FtChoice };

/**
 * "Find on FT": a modal search of FT.com for the security being tracked, so that its prices can also be fetched
 * from there. The search starts with the security's ISIN or else its name. Choosing a result gives its FT symbol (and
 * its ISIN, which FT shows for funds and ETFs, if the security has none); Skip tracks the security without one;
 * onClose (Escape, Cancel or a click outside) abandons tracking it.
 */
export default function FtMatchDialog({ name, isin, allowSkip = true, onChoose, onClose }: {
  name: string;
  /** the security's ISIN, if it has one */
  isin: string | null;
  /** whether to offer Skip (tracking without an FT symbol); not for a security that is already tracked */
  allowSkip?: boolean;
  onChoose: (choice: FtChoice) => void;
  onClose: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const [query, setQuery] = useState(isin ?? name);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [results, setResults] = useState<FtQuote[] | null>(null);

  async function search(q: string) {
    setBusy(true);
    setError(null);
    try {
      setResults(await api.ftSearch(q));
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
    void search(isin ?? name);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function onSearch(e: FormEvent) {
    e.preventDefault();
    if (query.trim()) void search(query.trim());
  }

  async function pick(r: FtQuote) {
    setBusy(true);
    let found: string | null = null;
    if (!isin && (r.assetClass === 'Funds' || r.assetClass === 'ETFs')) {
      try {
        found = (await api.ftIsin(r.symbol, r.assetClass)).isin;
      } catch {
        // the ISIN is a bonus: carry on without it
      }
    }
    onChoose({ ftSymbol: r.symbol, isin: found });
  }

  return (
    <dialog
      ref={ref}
      className="confirm-dialog lookup-dialog"
      aria-labelledby="ft-dialog-title"
      onCancel={(e) => { e.preventDefault(); onClose(); }}
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="confirm-body">
        <h2 id="ft-dialog-title">Find on FT</h2>
        <p className="muted">
          Choose the listing of <strong>{name}</strong> at FT.com to fetch its prices from there as well as Yahoo.
          Pick the one in the right currency.
        </p>
        <form onSubmit={onSearch} className="inline-actions">
          <input aria-label="Name, ticker or ISIN" value={query} maxLength={100} placeholder="Name, ticker or ISIN"
                 style={{ flex: '1 1 14rem' }} onChange={(e) => setQuery(e.target.value)} />
          <button className="btn form-submit" type="submit" disabled={busy}>{busy ? 'Please wait…' : 'Search'}</button>
        </form>
        <FormError message={error} />

        {results && results.length === 0 && <p className="muted">Nothing found at FT.com.</p>}
        {results && results.length > 0 && (
          <div className="table-scroll">
            <table>
              <thead>
                <tr><th aria-label="Select" /><th>Name</th><th>FT Symbol</th><th>Type</th></tr>
              </thead>
              <tbody>
                {results.map((r) => (
                  <tr key={r.symbol}>
                    <td>
                      <button type="button" className="btn secondary" disabled={busy} onClick={() => void pick(r)}
                              aria-label={`Use ${r.symbol}`}>
                        Use
                      </button>
                    </td>
                    <td>{r.name}</td>
                    <td>{r.symbol}</td>
                    <td>{r.assetClass ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="confirm-actions">
          <button type="button" className="btn secondary" disabled={busy} onClick={onClose}>Cancel</button>
          {allowSkip && (
            <button type="button" className="btn secondary" disabled={busy}
                    onClick={() => onChoose({ ftSymbol: null, isin: null })}>
              Skip (no FT prices)
            </button>
          )}
        </div>
      </div>
    </dialog>
  );
}
