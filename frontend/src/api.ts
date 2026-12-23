export type Role = 'ADMIN' | 'USER';

export interface UserInfo {
  username: string;
  /** may be missing for an account with no name */
  firstName?: string | null;
  role: Role;
}

export interface SessionStatus {
  user: UserInfo | null;
}

export interface AdminUser {
  id: number;
  username: string;
  email: string | null;
  role: Role;
  active: boolean;
  createdAt: string;
}

export type DayName = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

/** The state of the Demo account; restoreTime is London time, "HH:mm". */
export interface DemoStatus {
  demoEmail: string;
  demoUserExists: boolean;
  templateExists: boolean;
  templateUpdatedAt: string | null;
  lastRestoredAt: string | null;
  restoreDays: DayName[];
  restoreTime: string;
}

export interface SecurityResult {
  name: string;
  identifiers: {
    symbol: string;
    isin: string | null;
    sedol: string | null;
    cusip: string | null;
  };
  type: string | null;
  securityType: SecurityType;
  exchange: string | null;
  /** major currency, e.g. GBP even where the market quotes pence */
  currency: string | null;
  /** 100 if prices are quoted in the currency's minor unit (pence, cents), else 1 */
  priceDivisor: number;
  /** id of the matching row in the security table, or null if not on the watchlist */
  watchlistId: number | null;
}

export type SecurityType = 'STOCK' | 'FUND' | 'ETF' | 'BOND' | 'OTHER';

export interface SecurityIdentifiers {
  symbol: string | null;
  isin: string | null;
  sedol: string | null;
  cusip: string | null;
  /** the symbol at FT.com, used to fetch prices from there; optional */
  ftSymbol?: string | null;
}

/** A search result from FT.com: one listing of a security. */
export interface FtQuote {
  symbol: string;
  name: string;
  assetClass: string | null;
  xid: string | null;
}

/** A row of the security table (the watchlist). */
export interface Security {
  id: number;
  name: string;
  type: SecurityType;
  currency: string | null;
  exchange: string | null;
  priceDivisor: number;
  active: boolean;
  /** the source whose price is used for valuing when both have one for a date */
  preferredSource: PriceSourceName;
  identifiers: SecurityIdentifiers;
  /** the price table's coverage of the security */
  prices: PriceData;
}

export interface PriceData {
  fromDate: string | null;
  toDate: string | null;
  yahooCount: number;
  ftCount: number;
}

export type PriceSourceName = 'YAHOO' | 'FT';

export type SecurityInput = Omit<Security, 'id' | 'active' | 'prices' | 'preferredSource'> & { active?: boolean; preferredSource?: PriceSourceName };

export interface Portfolio {
  id: number;
  parentId: number | null;
  name: string;
  description: string | null;
  active: boolean;
  /** how many different securities the portfolio has held, on any date; if any, it cannot have sub-portfolios */
  holdingCount: number;
}

export type PortfolioInput = Omit<Portfolio, 'id' | 'holdingCount'>;

export interface Holding {
  id: number;
  /** the portfolio the holding is in: the one asked for or one of its sub-portfolios */
  portfolioId: number;
  portfolioName: string;
  securityId: number;
  securityName: string;
  symbol: string | null;
  currency: string | null;
  fromDate: string; // ISO date
  toDate: string | null; // null = currently held
  quantity: number;
  // the fields below are only filled in when the list is requested with an asOfDate
  /** latest closing price on or before the date, in the security's currency */
  price: number | null;
  priceDate: string | null;
  /** where the price came from: YAHOO or FT; null if there is none */
  priceSource: string | null;
  /** the time the price is as of (ISO instant), when the source gave one; null for a whole day's close */
  priceAsOf: string | null;
  /** quantity x price; null if the security has no price on or before the date */
  marketValue: number | null;
  /** cost of the quantity held by the average cost method; null if there are no trades */
  bookValue: number | null;
  averagePrice: number | null;
  /** the price before `price` (the latest one dated before priceDate); null if there is none */
  previousPrice: number | null;
  /** the date of previousPrice */
  previousPriceDate: string | null;
  /** quantity x (price - previousPrice); null if there is no previous price */
  dayGain: number | null;
}

export interface CashInput {
  portfolioId: number;
  date: string; // ISO date
  settlementDate?: string | null;
  amount: number; // positive = deposit, negative = withdrawal
  currency: string;
  description?: string | null;
  reference?: string | null;
  /** INTEREST records a positive amount as interest rather than as a deposit */
  type?: 'INTEREST';
}

export interface DividendInput {
  portfolioId: number;
  securityId: number;
  date: string;
  settlementDate?: string | null;
  amount: number; // positive, in the security's currency
  description?: string | null;
  reference?: string | null;
}

export interface TransferInput {
  fromPortfolioId: number;
  toPortfolioId: number;
  currency: string;
  date: string;
  settlementDate?: string | null;
  amount: number; // positive
  description?: string | null;
  reference?: string | null;
}

/** The transfer of a whole holding of a security (the quantity held on the date) from one portfolio to another. */
export interface HoldingTransferInput {
  fromPortfolioId: number;
  toPortfolioId: number;
  securityId: number;
  date: string;
  settlementDate?: string | null;
  description?: string | null;
  reference?: string | null;
}

export interface CashTransaction {
  transactionId: number;
  portfolioId: number;
  portfolioName: string;
  date: string;
  type: 'DEPOSIT' | 'WITHDRAWAL' | 'INTEREST';
  amount: number;
  currency: string | null;
  cashBalance: number;
  description: string | null;
}

export interface CashSummary {
  /** per portfolio and currency: the portfolio asked for and all its sub-portfolios, not added up */
  balances: { portfolioId: number; portfolioName: string; asOfDate: string; amount: number; currency: string }[];
  transactions: CashTransaction[];
}

export interface SuggestedPrice {
  date: string;
  price: number;
  source: 'DATABASE' | 'MARKET';
}

export interface TransactionUpdate {
  date: string;
  settlementDate: string | null;
  quantity?: number | null;
  price?: number | null;
  amount?: number | null;
  currency?: string | null;
  reference: string | null;
}

export type TransactionType = 'BUY' | 'SELL' | 'DEPOSIT' | 'WITHDRAWAL' | 'INTEREST' | 'DIVIDEND' | 'FX'
  | 'TRANSFER_INTERNAL_CASH' | 'TRANSFER_INTERNAL_HOLDING' | 'TRANSFER_IN' | 'TRANSFER_OUT';

/** A transaction as listed. Quantity is negative for a sell; security, quantity and price are null for cash. */
export interface FxTradeInput {
  date: string;
  settlementDate: string | null;
  fromCurrency: string;
  toCurrency: string;
  rate: number; // units of toCurrency per unit of fromCurrency
  fromAmount: number;
  toAmount: number;
  reference: string | null;
}

export interface TransactionItem {
  /** both sides of an FX trade; null for any other transaction */
  fx: { fromCurrency: string; fromAmount: number; toCurrency: string; toAmount: number } | null;
  id: number;
  type: TransactionType;
  date: string;
  settlementDate: string | null;
  securityId: number | null;
  securityName: string | null;
  quantity: number | null;
  price: number | null;
  currency: string;
  /** signed change to cash: negative for a buy or withdrawal */
  amount: number;
  reference: string | null;
  /** cash balance in `currency` after this transaction */
  runningBalance: number;
}

/** A portfolio's transactions in one currency, newest first. */
export interface TransactionList {
  /** the currency listed; null if the portfolio has no transactions */
  currency: string | null;
  /** every currency the portfolio has transactions in */
  currencies: string[];
  transactions: TransactionItem[];
}

export interface Currency {
  code: string;
  name: string;
  minorUnits: number | null;
}

export interface TradeInput {
  portfolioId: number;
  securityId: number;
  date: string; // ISO date
  settlementDate: string | null;
  quantity: number; // positive buys, negative sells
  price: number; // in the security's (major) currency
  description: string | null;
  reference: string | null;
  /** TRANSFER_IN (positive quantity) or TRANSFER_OUT (negative): a holding in or out with no cash; omitted for a buy or sell */
  type?: 'TRANSFER_IN' | 'TRANSFER_OUT';
}

export interface TradeResult {
  transactionId: number;
  portfolioId: number;
  securityId: number;
  date: string;
  settlementDate: string | null;
  quantity: number;
  price: number;
  description: string | null;
  reference: string | null;
  cashAmount: number; // signed change to cash (negative for a buy)
  currency: string;
  cashBalance: number; // balance in that currency afterwards
  holdingQuantity: number; // quantity now held
}

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public fieldErrors: Record<string, string> = {},
  ) {
    super(message);
  }
}

/** Spring sets the XSRF-TOKEN cookie; state-changing requests must echo it in a header. */
function csrfToken(): string | undefined {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : undefined;
}

let onUnauthorized: (() => void) | undefined;

/** Registers what to do when the server says the session is no longer valid. */
export function setUnauthorizedHandler(handler: (() => void) | undefined) {
  onUnauthorized = handler;
}

interface RequestOptions {
  json?: unknown;
  form?: Record<string, string>;
}

async function request<T>(method: 'GET' | 'POST' | 'PUT' | 'DELETE', url: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  let body: BodyInit | undefined;

  if (options.json !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.json);
  } else if (options.form) {
    body = new URLSearchParams(options.form); // browser sets the form content type
  }
  if (method !== 'GET') {
    const token = csrfToken();
    if (token) headers['X-XSRF-TOKEN'] = token;
  }

  let response: Response;
  try {
    response = await fetch(url, { method, headers, body, credentials: 'same-origin' });
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Please try again.');
  }

  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    let fieldErrors: Record<string, string> = {};
    try {
      const data = await response.json();
      if (typeof data.message === 'string' && data.message) message = data.message;
      if (data.fieldErrors) fieldErrors = data.fieldErrors;
    } catch {
      /* non-JSON error body */
    }
    // A 401 from anywhere but the auth endpoints means the session has expired.
    if (response.status === 401 && !url.startsWith(`${API}/auth/`)) onUnauthorized?.();
    throw new ApiError(response.status, message, fieldErrors);
  }

  if (response.status === 204) return undefined as T;
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** The app is served under a path prefix (Vite's `base`); API calls carry it too. */
const API = `${import.meta.env.BASE_URL.replace(/\/$/, '')}/api`;

/** Where a browser goes to log in: the backend sends it on to the shared identity provider. */
export const loginUrl = `${API}/auth/login`;

export const api = {
  status: () => request<SessionStatus>('GET', `${API}/auth/status`),
  /** Ends the session here; the response says where to go to end the identity provider's session too. */
  logout: () => request<{ logoutUrl: string }>('POST', `${API}/auth/logout`),
  listUsers: () => request<AdminUser[]>('GET', `${API}/users`),
  updateUser: (id: number, input: { active: boolean }) =>
    request<AdminUser>('PUT', `${API}/users/${id}`, { json: input }),
  demoStatus: () => request<DemoStatus>('GET', `${API}/demo`),
  useCurrentDataAsDemoTemplate: () => request<DemoStatus>('POST', `${API}/demo/template`),
  restoreDemoData: () => request<DemoStatus>('POST', `${API}/demo/restore`),
  setDemoSchedule: (input: { days: DayName[]; time: string }) =>
    request<DemoStatus>('PUT', `${API}/demo/schedule`, { json: input }),
  searchSecurities: (q: string) =>
    request<SecurityResult[]>('GET', `${API}/securities/search?q=${encodeURIComponent(q)}`),
  ftSearch: (q: string) => request<FtQuote[]>('GET', `${API}/securities/ft-search?q=${encodeURIComponent(q)}`),
  ftIsin: (symbol: string, assetClass: string) =>
    request<{ isin: string | null }>('GET',
      `${API}/securities/ft-isin?symbol=${encodeURIComponent(symbol)}&assetClass=${encodeURIComponent(assetClass)}`),
  refreshPriceHistory: () =>
    request<{ pricesStored: number; securitiesFailed: number }>('POST', `${API}/securities/prices/refresh-history`),
  listFxPairs: () => request<FxPair[]>('GET', `${API}/fx/pairs`),
  refreshFxRates: () => request<{ ratesStored: number; pairsFailed: number }>('POST', `${API}/fx/refresh`),
  refreshFxRateHistory: () =>
    request<{ ratesStored: number; pairsFailed: number }>('POST', `${API}/fx/refresh-history`),
  refreshPrices: () =>
    request<{ pricesStored: number; securitiesFailed: number }>('POST', `${API}/securities/prices/refresh`),
  listSecurities: () => request<Security[]>('GET', `${API}/securities`),
  createSecurity: (input: SecurityInput) => request<Security>('POST', `${API}/securities`, { json: input }),
  updateSecurity: (id: number, input: SecurityInput) =>
    request<Security>('PUT', `${API}/securities/${id}`, { json: input }),
  deleteSecurity: (id: number) => request<void>('DELETE', `${API}/securities/${id}`),
  listPortfolios: () => request<Portfolio[]>('GET', `${API}/portfolios`),
  /**
   * The holdings of the portfolio and of all its sub-portfolios. Without asOfDate: every holding period, unvalued.
   * With it: the holdings in force on that date, valued. With versusDate (earlier than asOfDate): the gain is the change
   * in value since that date, rather than since the previous price.
   */
  listHoldings: (portfolioId: number, asOfDate?: string, versusDate?: string) =>
    request<Holding[]>('GET',
      `${API}/portfolios/${portfolioId}/holdings${asOfDate
        ? `?asOfDate=${asOfDate}${versusDate ? `&versusDate=${versusDate}` : ''}` : ''}`),
  /** The holdings of the portfolio and its sub-portfolios added up across currencies in the user's reference currency. */
  getHoldingTotals: (portfolioId: number, asOfDate: string, versusDate: string, includeCash: boolean, include?: string[]) =>
    request<HoldingTotals>('GET',
      `${API}/portfolios/${portfolioId}/holdings/totals?asOfDate=${asOfDate}&versusDate=${versusDate}&includeCash=${includeCash}${include ? `&include=${include.map(encodeURIComponent).join(",")}` : ""}`),
  /** The holdings valued on a series of dates from..to (inclusive), added up in the reference currency, for the graphs; include limits them to the "portfolioId:securityId" given. */
  getHoldingHistory: (portfolioId: number, fromDate: string, toDate: string, includeCash: boolean, include?: string[]) =>
    request<HoldingHistory>('GET',
      `${API}/portfolios/${portfolioId}/holdings/history?fromDate=${fromDate}&toDate=${toDate}&includeCash=${includeCash}${include ? `&include=${include.map(encodeURIComponent).join(",")}` : ""}`),
  /** The most recent transactions in one currency (default: the currency of the latest transaction). */
  listTransactions: (portfolioId: number, currency?: string) =>
    request<TransactionList>('GET',
      `${API}/portfolios/${portfolioId}/transactions${currency ? `?currency=${encodeURIComponent(currency)}` : ''}`),
  /** The exchange rate on a date as Yahoo has it (units of `to` per unit of `from`). */
  getFxQuote: (from: string, to: string, date: string) =>
    request<{ rate: number; rateDate: string }>('GET', `${API}/fx/quote?from=${from}&to=${to}&date=${date}`),
  createFxTrade: (portfolioId: number, input: FxTradeInput) =>
    request<TransactionItem>('POST', `${API}/portfolios/${portfolioId}/fx-trades`, { json: input }),
  updateFxTrade: (portfolioId: number, id: number, input: FxTradeInput) =>
    request<TransactionItem>('PUT', `${API}/portfolios/${portfolioId}/fx-trades/${id}`, { json: input }),
  listCurrencies: () => request<Currency[]>('GET', `${API}/currencies`),
  /** The currency the user's totals across currencies are shown in. */
  getReferenceCurrency: () => request<{ referenceCurrency: string }>('GET', `${API}/settings/reference-currency`),
  setReferenceCurrency: (referenceCurrency: string) =>
    request<{ referenceCurrency: string }>('PUT', `${API}/settings/reference-currency`, { json: { referenceCurrency } }),
  /** The cash balances of the portfolio and its sub-portfolios in force on the date (the latest if omitted). */
  getCashBalances: (portfolioId: number, asOfDate?: string) =>
    request<CashSummary>('GET', `${API}/cash?portfolioId=${portfolioId}${asOfDate ? `&asOfDate=${asOfDate}` : ''}`),
  /** A price for a trade: the latest close on or before the date, from the price table or else the market. */
  getSuggestedPrice: (securityId: number, date?: string) =>
    request<SuggestedPrice>('GET', `${API}/securities/${securityId}/suggested-price${date ? `?date=${date}` : ''}`),
  /** Trade: quantity (negative to sell) and price; cash: amount (negative to withdraw) and currency. */
  updateTransaction: (portfolioId: number, id: number, input: TransactionUpdate) =>
    request<TransactionItem>('PUT', `${API}/portfolios/${portfolioId}/transactions/${id}`, { json: input }),
  deleteTransaction: (portfolioId: number, id: number) =>
    request<void>('DELETE', `${API}/portfolios/${portfolioId}/transactions/${id}`),
  createTransfer: (input: TransferInput) => request<unknown>('POST', `${API}/transfers`, { json: input }),
  createHoldingTransfer: (input: HoldingTransferInput) =>
    request<unknown>('POST', `${API}/transfers/holding`, { json: input }),
  createDividend: (input: DividendInput) => request<unknown>('POST', `${API}/dividends`, { json: input }),
  createTrade: (input: TradeInput) => request<TradeResult>('POST', `${API}/trades`, { json: input }),
  createCashTransaction: (input: CashInput) => request<CashTransaction>('POST', `${API}/cash`, { json: input }),
  createPortfolio: (input: PortfolioInput) => request<Portfolio>('POST', `${API}/portfolios`, { json: input }),
  updatePortfolio: (id: number, input: PortfolioInput) =>
    request<Portfolio>('PUT', `${API}/portfolios/${id}`, { json: input }),
  moveHoldings: (fromPortfolioId: number, toPortfolioId: number, securityIds: number[]) =>
    request<void>('POST', `${API}/portfolios/${fromPortfolioId}/move-holdings`, { json: { toPortfolioId, securityIds } }),
  deletePortfolio: (id: number) => request<void>('DELETE', `${API}/portfolios/${id}`),
};

export interface FxPair {
  baseCurrency: string;
  quoteCurrency: string;
  fromDate: string;
  toDate: string;
  count: number;
}

export interface TotalAmounts {
  marketValue: number;
  bookValue: number;
  cash: number;
  gain: number;
  gainBase: number;
  dayGain: number;
  dayBase: number;
}

/** The value of a portfolio's holdings on one sampled date, in the reference currency. */
export interface HoldingHistoryPoint {
  date: string;
  marketValue: number;
  bookValue: number;
  /** market value less book value, of the holdings that have both */
  gain: number;
  /** each security's market value (and cash, with a null securityId, if it was asked for), largest first */
  /** price: the closing price in the security's own currency (null for cash) */
  items: { securityId: number | null; name: string; marketValue: number; price: number | null }[];
}

export interface HoldingHistory {
  referenceCurrency: string;
  points: HoldingHistoryPoint[];
  missingRates: string[];
}

export interface HoldingTotals {
  referenceCurrency: string;
  asOfDate: string;
  versusDate: string | null;
  total: TotalAmounts;
  currencies: { currency: string; fxRate: number | null; fxRateDate: string | null }[];
  missingRates: string[];
  complete: boolean;
}
