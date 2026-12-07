import { useState, type ReactNode } from 'react';
import { api, type FtQuote, type Security, type SecurityInput, type SecurityResult } from '../api';
import { ftCurrency, inputFromFt, inputFromYahoo } from '../lookup';
import FtMatchDialog from './FtMatchDialog';
import YahooMatchDialog from './YahooMatchDialog';

/** Something found by a lookup that can be tracked: a Yahoo result, or an FT listing. */
export type Candidate = { kind: 'yahoo'; result: SecurityResult } | { kind: 'ft'; quote: FtQuote };

/**
 * Tracking a security found by a lookup. From Yahoo, a fund or ETF first has its listing at FT chosen ("Find on FT"); a
 * stock is tracked straight away, as FT prices are not wanted for stocks. From
 * FT, a fund or ETF has its ISIN read from FT and is looked up at Yahoo by it (preferring the listing in the FT
 * listing's currency); a stock, which has no ISIN, goes through "Find on Yahoo". The dialogs to render are returned
 * as {@code dialogs}; {@code busy} is true while the security is being created.
 */
export function useTracking({ onTracked, onError }: {
  onTracked: (created: Security) => void;
  onError: (message: string) => void;
}): { track: (c: Candidate) => void; busy: boolean; dialogs: ReactNode } {
  const [busy, setBusy] = useState(false);
  const [findingOnFt, setFindingOnFt] = useState<SecurityResult | null>(null);
  const [findingOnYahoo, setFindingOnYahoo] = useState<FtQuote | null>(null);

  async function create(input: SecurityInput) {
    setBusy(true);
    try {
      onTracked(await api.createSecurity(input));
    } catch (err) {
      onError(err instanceof Error ? err.message : 'Could not track the security.');
    } finally {
      setBusy(false);
    }
  }

  async function trackFromFt(q: FtQuote) {
    if (q.assetClass === 'Funds' || q.assetClass === 'ETFs') {
      setBusy(true);
      try {
        const { isin } = await api.ftIsin(q.symbol, q.assetClass);
        if (isin) {
          const found = await api.searchSecurities(isin);
          const currency = ftCurrency(q.symbol).currency;
          const yahoo = found.find((r) => r.currency === currency) ?? found[0] ?? null;
          setBusy(false);
          return void create(inputFromFt(q, isin, yahoo));
        }
      } catch {
        // no ISIN or no answer from Yahoo: let the user find it on Yahoo instead
      }
      setBusy(false);
    }
    setFindingOnYahoo(q);
  }

  function track(c: Candidate) {
    // a stock needs no FT prices, so it is tracked straight away; a fund or ETF is matched to its FT listing
    if (c.kind === 'yahoo' && c.result.securityType === 'STOCK') void create(inputFromYahoo(c.result, { ftSymbol: null, isin: null }));
    else if (c.kind === 'yahoo') setFindingOnFt(c.result);
    else void trackFromFt(c.quote);
  }

  const dialogs = (
    <>
      {findingOnFt && (
        <FtMatchDialog
          name={findingOnFt.name}
          isin={findingOnFt.identifiers.isin}
          onClose={() => setFindingOnFt(null)}
          onChoose={(choice) => {
            const r = findingOnFt;
            setFindingOnFt(null);
            void create(inputFromYahoo(r, choice));
          }}
        />
      )}
      {findingOnYahoo && (
        <YahooMatchDialog
          name={findingOnYahoo.name}
          onClose={() => setFindingOnYahoo(null)}
          onChoose={(yahoo) => {
            const q = findingOnYahoo;
            setFindingOnYahoo(null);
            void create(inputFromFt(q, null, yahoo));
          }}
        />
      )}
    </>
  );

  return { track, busy, dialogs };
}
