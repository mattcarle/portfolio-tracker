import type { FtQuote } from '../api';
import { ftCurrency } from '../lookup';

/** FT search results: one row per listing, with a button to track (or use) it. */
export default function FtResultsTable({ results, isTracked, busy, actionLabel, actionTitle, onAction, showTracked }: {
  results: FtQuote[];
  /** whether a listing is already tracked */
  isTracked: (q: FtQuote) => boolean;
  busy: boolean;
  /** the button: "+" on the page (disabled when tracked), "Use" in the dialog (always enabled) */
  actionLabel: string;
  actionTitle: (q: FtQuote) => string;
  onAction: (q: FtQuote) => void;
  showTracked: boolean;
}) {
  return (
    <div className="table-scroll">
      <table>
        <thead>
          <tr>
            <th aria-label="Select" />
            <th>Name</th><th>FT Symbol</th><th>Type</th><th>Currency</th>
            {showTracked && <th>Tracked</th>}
          </tr>
        </thead>
        <tbody>
          {results.map((q) => {
            const tracked = isTracked(q);
            return (
              <tr key={q.symbol}>
                <td>
                  <button type="button" className={showTracked ? 'icon-btn' : 'btn secondary'}
                          disabled={busy || (showTracked && tracked)} title={actionTitle(q)}
                          aria-label={actionTitle(q)} onClick={() => onAction(q)}>
                    {actionLabel}
                  </button>
                </td>
                <td>{q.name}</td>
                <td>{q.symbol}</td>
                <td>{q.assetClass ?? '—'}</td>
                <td>{ftCurrency(q.symbol).currency ?? '—'}</td>
                {showTracked && <td className="tick">{tracked && <span title="Tracked" aria-label="Tracked">✓</span>}</td>}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
