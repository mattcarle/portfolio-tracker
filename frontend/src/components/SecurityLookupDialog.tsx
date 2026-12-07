import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api, type FtQuote, type Security, type SecurityResult } from '../api';
import { FormError } from './ui';
import FtResultsTable from './FtResultsTable';
import LookupOptionsFields from './LookupOptionsFields';
import { useTracking } from './useTracking';
import { DEFAULT_OPTIONS, filterFt, filterYahoo, type LookupOptions } from '../lookup';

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
  const [options, setOptions] = useState<LookupOptions>(DEFAULT_OPTIONS);
  const source = options.source;
  const [ftResults, setFtResults] = useState<FtQuote[] | null>(null);
  /** the securities already tracked, to recognise an FT listing that is */
  const [tracked, setTracked] = useState<Security[]>([]);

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
      if (source === 'FT') setFtResults(await api.ftSearch(q));
      else setResults(await api.searchSecurities(q));
    } catch (err) {
      setResults(null);
      setFtResults(null);
      setError(err instanceof Error ? err.message : 'Search failed.');
    } finally {
      setBusy(false);
    }
  }

  const { track, busy: adding, dialogs } = useTracking({
    onTracked: (created) => onPick(created.id, created),
    onError: setError,
  });

  useEffect(() => {
    api.listSecurities().then(setTracked).catch(() => { /* only used to spot what is already tracked */ });
  }, []);

  function pick(r: SecurityResult) {
    if (r.watchlistId !== null) return onPick(r.watchlistId);
    track({ kind: 'yahoo', result: r });
  }

  function pickFt(q: FtQuote) {
    const existing = tracked.find((t) => t.identifiers.ftSymbol === q.symbol);
    if (existing) return onPick(existing.id);
    track({ kind: 'ft', quote: q });
  }

  // only what is of the kind and currency asked for
  const shownFt = ftResults && filterFt(ftResults, options);
  const shownYahoo = results && filterYahoo(results, options);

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
        <LookupOptionsFields idPrefix="dialog-lookup" value={options} onChange={setOptions}
                             onSourceChange={() => { setResults(null); setFtResults(null); setError(null); }} />
        <form onSubmit={onSearch} className="inline-actions">
          <input id="lookup-q" aria-label="Name or identifier" value={query} maxLength={100} autoFocus
                 placeholder="Name or identifier" style={{ flex: '1 1 14rem' }}
                 onChange={(e) => setQuery(e.target.value)} />
          <button className="btn form-submit" type="submit" disabled={busy || adding}>{busy ? 'Please wait…' : 'Search'}</button>
        </form>
        <FormError message={error} />

        {source === 'FT' && shownFt && shownFt.length === 0 && <p className="muted">No matching securities found.</p>}
        {source === 'FT' && shownFt && shownFt.length > 0 && (
          <FtResultsTable results={shownFt} busy={busy || adding} showTracked={false} actionLabel="Use"
                          isTracked={() => false}
                          actionTitle={(q) => tracked.some((t) => t.identifiers.ftSymbol === q.symbol)
                            ? `Use ${q.name} (already tracked)` : `Track ${q.name} (${q.symbol}) and use`}
                          onAction={pickFt} />
        )}
        {source === 'YAHOO' && shownYahoo && shownYahoo.length === 0 && <p className="muted">No matching securities found.</p>}
        {source === 'YAHOO' && shownYahoo && shownYahoo.length > 0 && (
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
                {shownYahoo!.map((r) => (
                  <tr key={r.identifiers.symbol}>
                    <td>
                      <button type="button" className="btn secondary" disabled={busy || adding} onClick={() => pick(r)}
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
      {dialogs}
    </dialog>
  );
}
