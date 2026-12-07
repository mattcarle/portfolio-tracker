import type { FtQuote, SecurityInput, SecurityResult, SecurityType } from './api';

/** Where a security lookup searches. */
export type Source = 'FT' | 'YAHOO';

/** What the user chose at FT.com for a security found at Yahoo (or nothing, if skipped). */
export interface FtChoice {
  ftSymbol: string | null;
  isin: string | null;
}

/** Our security type for FT's kind of instrument. */
export function ftType(assetClass: string | null): SecurityType {
  return assetClass === 'Funds' ? 'FUND' : assetClass === 'ETFs' ? 'ETF' : assetClass === 'Equities' ? 'STOCK' : 'OTHER';
}

const ISIN_LIKE = /^[A-Z]{2}[A-Z0-9]{9}\d$/;

/**
 * The currency of an FT listing, from its symbol: the last part of VALL:LSE:GBP, or of an ISIN symbol such as
 * GB00B8XYYQ86:GBP; none for an equity (VOD:LSE). FT's GBX is pence: GBP with a price divisor of 100.
 */
export function ftCurrency(symbol: string): { currency: string | null; divisor: number } {
  const parts = symbol.split(':');
  const code = parts.length === 3 ? parts[2] : parts.length === 2 && ISIN_LIKE.test(parts[0]) ? parts[1] : null;
  if (code === null || !/^[A-Z]{3}$/.test(code)) return { currency: null, divisor: 1 };
  return code === 'GBX' ? { currency: 'GBP', divisor: 100 } : { currency: code, divisor: 1 };
}

/** The security to track for a result found at Yahoo, with the FT choice (if any). */
export function inputFromYahoo(r: SecurityResult, ft: FtChoice): SecurityInput {
  return {
    name: r.name,
    type: r.securityType,
    currency: r.currency,
    exchange: r.exchange,
    priceDivisor: r.priceDivisor,
    identifiers: { ...r.identifiers, isin: r.identifiers.isin ?? ft.isin, ftSymbol: ft.ftSymbol },
  };
}

/**
 * The security to track for a listing found at FT. Yahoo's result for it (found by ISIN, or chosen by the user)
 * supplies the symbol, currency and the rest; without one the security is built from what FT says.
 */
export function inputFromFt(q: FtQuote, isin: string | null, yahoo: SecurityResult | null): SecurityInput {
  if (yahoo) return inputFromYahoo(yahoo, { ftSymbol: q.symbol, isin });
  const { currency, divisor } = ftCurrency(q.symbol);
  return {
    name: q.name,
    type: ftType(q.assetClass),
    currency,
    exchange: null,
    priceDivisor: divisor,
    identifiers: { symbol: null, isin, sedol: null, cusip: null, ftSymbol: q.symbol },
  };
}

/** The kind of security a lookup is for. */
export type Kind = 'FUND' | 'ETF' | 'STOCK';

/** What a lookup is restricted to: an optional currency (a 3-letter code, or empty), the kind and where to search. */
export interface LookupOptions {
  currency: string;
  kind: Kind;
  source: Source;
}

export const DEFAULT_OPTIONS: LookupOptions = { currency: '', kind: 'FUND', source: 'FT' };

/** The options after choosing a kind: funds and ETFs are looked up at FT, stocks at Yahoo. */
export function withKind(o: LookupOptions, kind: Kind): LookupOptions {
  return { ...o, kind, source: kind === 'STOCK' ? 'YAHOO' : 'FT' };
}

/** The FT results of the kind and currency asked for. A listing whose currency FT does not give (a stock) stays. */
export function filterFt(results: FtQuote[], o: LookupOptions): FtQuote[] {
  return results.filter((q) => ftType(q.assetClass) === o.kind
    && (o.currency === '' || (ftCurrency(q.symbol).currency ?? o.currency) === o.currency));
}

/** The Yahoo results of the kind and currency asked for. A result without a currency stays. */
export function filterYahoo(results: SecurityResult[], o: LookupOptions): SecurityResult[] {
  return results.filter((r) => r.securityType === o.kind
    && (o.currency === '' || (r.currency ?? o.currency) === o.currency));
}
