import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { api, type FxPair, type FtQuote, type PriceSourceName, type Security, type SecurityResult } from '../api';
import { Card, Field, FormError, SubmitButton } from '../components/ui';
import { localeDate } from '../dates';
import FtMatchDialog from '../components/FtMatchDialog';
import FtResultsTable from '../components/FtResultsTable';
import LookupOptionsFields from '../components/LookupOptionsFields';
import { useTracking } from '../components/useTracking';
import { DEFAULT_OPTIONS, filterFt, filterYahoo, type LookupOptions } from '../lookup';

export default function SecurityLookupPage() {
  const [query, setQuery] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [options, setOptions] = useState<LookupOptions>(DEFAULT_OPTIONS);
  const source = options.source;
  const [results, setResults] = useState<SecurityResult[] | null>(null);
  const [ftResults, setFtResults] = useState<FtQuote[] | null>(null);

  const [watchlist, setWatchlist] = useState<Security[] | null>(null);
  const [watchlistError, setWatchlistError] = useState<string | null>(null);
  /** the tracked security whose FT listing is being chosen */
  const [findingOnFt, setFindingOnFt] = useState<Security | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [refreshNotice, setRefreshNotice] = useState<string | null>(null);
  const [pairs, setPairs] = useState<FxPair[] | null>(null);
  const [pairsError, setPairsError] = useState<string | null>(null);
  const [refreshingRates, setRefreshingRates] = useState(false);
  const [ratesNotice, setRatesNotice] = useState<string | null>(null);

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

  /** Sets the price source a tracked security is valued from. */
  async function setPreferredSource(s: Security, preferredSource: PriceSourceName) {
    setWatchlistError(null);
    try {
      const updated = await api.updateSecurity(s.id, {
        name: s.name, type: s.type, currency: s.currency, exchange: s.exchange, priceDivisor: s.priceDivisor,
        active: s.active, preferredSource, identifiers: s.identifiers,
      });
      setWatchlist((prev) => prev && prev.map((x) => (x.id === updated.id ? updated : x)));
    } catch (err) {
      setWatchlistError(err instanceof Error ? err.message : 'Could not set the preferred price source.');
    }
  }

  /** Gives a tracked security the FT symbol chosen (and the ISIN FT shows for it, if it has none). */
  async function setFtSymbol(s: Security, ftSymbol: string, isin: string | null) {
    setWatchlistError(null);
    try {
      const updated = await api.updateSecurity(s.id, {
        name: s.name, type: s.type, currency: s.currency, exchange: s.exchange, priceDivisor: s.priceDivisor,
        active: s.active, identifiers: { ...s.identifiers, isin: s.identifiers.isin ?? isin, ftSymbol },
      });
      setWatchlist((prev) => prev && prev.map((x) => (x.id === updated.id ? updated : x)));
    } catch (err) {
      setWatchlistError(err instanceof Error ? err.message : 'Could not set the FT symbol.');
    }
  }

  function sourceSelect(s: Security) {
    return (
      <select value={s.preferredSource} aria-label={`Preferred price source for ${s.name}`}
              onChange={(e) => void setPreferredSource(s, e.target.value as PriceSourceName)}>
        <option value="YAHOO">Yahoo</option>
        <option value="FT">FT</option>
      </select>
    );
  }

  const loadPairs = useCallback(async () => {
    try {
      setPairs(await api.listFxPairs());
    } catch (err) {
      setPairsError(err instanceof Error ? err.message : 'Could not load the currency pairs.');
    }
  }, []);

  useEffect(() => { void loadPairs(); }, [loadPairs]);

  async function getLatestRates(history = false) {
    setRefreshingRates(true);
    setRatesNotice(null);
    setPairsError(null);
    try {
      const result = await (history ? api.refreshFxRateHistory() : api.refreshFxRates());
      setRatesNotice(`${result.ratesStored} rate${result.ratesStored === 1 ? '' : 's'} added or updated`
        + (result.pairsFailed > 0 ? `; ${result.pairsFailed} pair(s) could not be updated.` : '.'));
      await loadPairs();
    } catch (err) {
      setPairsError(err instanceof Error ? err.message : 'Could not refresh the rates.');
    } finally {
      setRefreshingRates(false);
    }
  }

  async function getLatestPrices(history = false) {
    setRefreshing(true);
    setRefreshNotice(null);
    setWatchlistError(null);
    try {
      const result = await (history ? api.refreshPriceHistory() : api.refreshPrices());
      setRefreshNotice(`${result.pricesStored} price${result.pricesStored === 1 ? '' : 's'} added or updated`
        + (result.securitiesFailed > 0 ? `; ${result.securitiesFailed} security(ies) could not be updated.` : '.'));
      await loadWatchlist();
    } catch (err) {
      setWatchlistError(err instanceof Error ? err.message : 'Could not refresh the prices.');
    } finally {
      setRefreshing(false);
    }
  }

  const { track, busy: adding, dialogs } = useTracking({
    onTracked: (created) => {
      setResults((prev) => prev && prev.map((x) => (x.identifiers.symbol === created.identifiers.symbol
        ? { ...x, watchlistId: created.id } : x)));
      setWatchlist((prev) => (prev ? [...prev, created].sort((a, b) => a.name.localeCompare(b.name)) : prev));
    },
    onError: (message) => {
      setError(message);
      void loadWatchlist();
    },
  });

  // only what is of the kind and currency asked for
  const shownFt = ftResults && filterFt(ftResults, options);
  const shownYahoo = results && filterYahoo(results, options);

  return (
    <div className="stack has-wider">
      <Card title="Security Lookup" subtitle="Search by name, symbol, ISIN, SEDOL or CUSIP." wide as="section">
        <form onSubmit={onSubmit}>
          <LookupOptionsFields idPrefix="lookup" value={options} onChange={setOptions}
                               onSourceChange={() => { setResults(null); setFtResults(null); setError(null); }} />
          <Field label="Name or identifier" id="q" value={query} onChange={setQuery} maxLength={100} autoFocus />
          <SubmitButton busy={busy}>Search</SubmitButton>
        </form>
        <FormError message={error} />

        {source === 'FT' && shownFt && shownFt.length === 0 && <p className="muted">No matching securities found.</p>}
        {source === 'FT' && shownFt && shownFt.length > 0 && (
          <FtResultsTable results={shownFt} busy={adding} showTracked actionLabel="+"
                          isTracked={(q) => (watchlist ?? []).some((w) => w.identifiers.ftSymbol === q.symbol)}
                          actionTitle={(q) => `Track ${q.name} (${q.symbol})`}
                          onAction={(q) => track({ kind: 'ft', quote: q })} />
        )}
        {source === 'YAHOO' && shownYahoo && shownYahoo.length === 0 && <p className="muted">No matching securities found.</p>}
        {source === 'YAHOO' && shownYahoo && shownYahoo.length > 0 && (
          <table>
            <thead>
              <tr>
                <th aria-label="Track this security" />
                <th>Name</th><th>Symbol</th><th>ISIN</th><th>Type</th><th>Currency</th>
                <th>Tracked</th>
              </tr>
            </thead>
            <tbody>
              {shownYahoo!.map((r) => {
                const onWatchlist = r.watchlistId !== null;
                return (
                  <tr key={r.identifiers.symbol}>
                    <td>
                      <button
                        type="button"
                        className="icon-btn"
                        title="Track this security"
                        aria-label={`Track ${r.name}`}
                        disabled={onWatchlist || adding}
                        onClick={() => track({ kind: 'yahoo', result: r })}
                      >
                        +
                      </button>
                    </td>
                    <td>{r.name}{r.exchange && <div className="muted">{r.exchange}</div>}</td>
                    <td>{r.identifiers.symbol}</td>
                    <td>{r.identifiers.isin ?? '—'}</td>
                    <td>{r.type ?? '—'}</td>
                    <td>{r.currency ?? '—'}{r.priceDivisor === 100 && <div className="muted">quoted in minor units</div>}</td>
                    <td className="tick">{onWatchlist && <span title="Tracked" aria-label="Tracked">✓</span>}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </Card>

      <Card title="Tracked Securities" wider as="section">
        <FormError message={watchlistError} />
        <div className="button-row">
          <button className="btn form-submit in-card" type="button" disabled={refreshing} onClick={() => void getLatestPrices()}>
            {refreshing ? 'Please wait…' : 'Get Latest Prices'}
          </button>
          <button className="btn form-submit in-card" type="button" disabled={refreshing}
                  title="Fetch the prices again from the date of each security's earliest holding"
                  onClick={() => void getLatestPrices(true)}>
            {refreshing ? 'Please wait…' : 'Refresh Historical Prices'}
          </button>
        </div>
        {refreshNotice && <p className="muted" role="status">{refreshNotice}</p>}
        {watchlist === null && !watchlistError && <p className="muted">Loading…</p>}
        {watchlist && watchlist.length === 0 && <p className="muted">No tracked securities yet.</p>}
        {watchlist && watchlist.length > 0 && (
          <>
          {/* narrow screens show cards (see the stylesheet) instead of the table */}
          <div className="tracked-cards">
            {watchlist.map((s) => (
              <article className="tracked-card" key={s.id}>
                <h4>{s.name}</h4>
                {s.exchange && <p className="tc-sub muted">{s.exchange}</p>}
                <dl>
                  <div><dt>Symbol</dt><dd>{s.identifiers.symbol ?? '—'}</dd></div>
                  <div><dt>ISIN</dt><dd>{s.identifiers.isin ?? '—'}</dd></div>
                  <div><dt>FT Symbol</dt><dd>{s.identifiers.ftSymbol ?? '—'}</dd></div>
                  <div><dt>Type</dt><dd>{s.type}</dd></div>
                  <div>
                    <dt>Currency</dt>
                    <dd>{s.currency ?? '—'}{s.priceDivisor === 100 && <span className="muted"> (minor units)</span>}</dd>
                  </div>
                  <div>
                    <dt>Prices</dt>
                    <dd>
                      {s.prices.fromDate && s.prices.toDate
                        ? `${localeDate(s.prices.fromDate)} – ${localeDate(s.prices.toDate)}` : '—'}
                    </dd>
                  </div>
                  <div><dt>Yahoo prices</dt><dd>{s.prices.yahooCount.toLocaleString()}</dd></div>
                  <div><dt>FT prices</dt><dd>{s.prices.ftCount.toLocaleString()}</dd></div>
                  <div><dt>Preferred source</dt><dd>{sourceSelect(s)}</dd></div>
                </dl>
                <button type="button" className="btn secondary form-submit in-card tc-find"
                        aria-label={`Find ${s.name} on FT`} onClick={() => setFindingOnFt(s)}>
                  Find on FT
                </button>
              </article>
            ))}
          </div>
          <div className="table-scroll tracked-table">
          <table>
            <thead>
              <tr><th>Name</th><th>Symbol</th><th>ISIN</th><th>FT Symbol</th><th>Type</th><th>Currency</th>
                <th>Prices From</th><th>Prices To</th><th className="num">Yahoo</th><th className="num">FT</th><th>Preferred Source</th>
                <th aria-label="Find on FT" /></tr>
            </thead>
            <tbody>
              {watchlist.map((s) => (
                <tr key={s.id}>
                  <td>{s.name}{s.exchange && <div className="muted">{s.exchange}</div>}</td>
                  <td>{s.identifiers.symbol ?? '—'}</td>
                  <td>{s.identifiers.isin ?? '—'}</td>
                  <td>{s.identifiers.ftSymbol ?? '—'}</td>
                  <td>{s.type}</td>
                  <td>{s.currency ?? '—'}{s.priceDivisor === 100 && <div className="muted">quoted in minor units</div>}</td>
                  <td>{s.prices.fromDate ? localeDate(s.prices.fromDate) : '—'}</td>
                  <td>{s.prices.toDate ? localeDate(s.prices.toDate) : '—'}</td>
                  <td className="num">{s.prices.yahooCount.toLocaleString()}</td>
                  <td className="num">{s.prices.ftCount.toLocaleString()}</td>
                  <td>{sourceSelect(s)}</td>
                  <td>
                    <button type="button" className="btn secondary form-submit in-card" style={{ minWidth: 0, whiteSpace: 'nowrap' }}
                            aria-label={`Find ${s.name} on FT`} onClick={() => setFindingOnFt(s)}>
                      Find on FT
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          </div>
          </>
        )}
      </Card>
      <Card title="Currency Pairs" wider as="section">
        <FormError message={pairsError} />
        <div className="button-row">
          <button className="btn form-submit in-card" type="button" disabled={refreshingRates}
                  onClick={() => void getLatestRates()}>
            {refreshingRates ? 'Please wait…' : 'Get Latest Rates'}
          </button>
          <button className="btn form-submit in-card" type="button" disabled={refreshingRates}
                  title="Fetch the rates again from the date each currency was first held"
                  onClick={() => void getLatestRates(true)}>
            {refreshingRates ? 'Please wait…' : 'Refresh Historical Rates'}
          </button>
        </div>
        {ratesNotice && <p className="muted" role="status">{ratesNotice}</p>}
        {pairs === null && !pairsError && <p className="muted">Loading…</p>}
        {pairs && pairs.length === 0 && <p className="muted">No exchange rates yet.</p>}
        {pairs && pairs.length > 0 && (
          <div className="table-scroll">
            <table>
              <thead>
                <tr><th>Pair</th><th>Rates From</th><th>Rates To</th><th className="num">Count</th></tr>
              </thead>
              <tbody>
                {pairs.map((p) => (
                  <tr key={p.baseCurrency + p.quoteCurrency}>
                    <td>{p.baseCurrency}/{p.quoteCurrency}</td>
                    <td>{localeDate(p.fromDate)}</td>
                    <td>{localeDate(p.toDate)}</td>
                    <td className="num">{p.count.toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
      {dialogs}
      {findingOnFt && (
        <FtMatchDialog
          name={findingOnFt.name}
          isin={findingOnFt.identifiers.isin}
          allowSkip={false}
          onClose={() => setFindingOnFt(null)}
          onChoose={(choice) => {
            const s = findingOnFt;
            setFindingOnFt(null);
            if (choice.ftSymbol) void setFtSymbol(s, choice.ftSymbol, choice.isin);
          }}
        />
      )}
    </div>
  );
}
