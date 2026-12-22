import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, type Currency, type Security, type SuggestedPrice, type TransactionItem, type TransactionList, type TransactionType } from '../api';
import { addWorkingDays, localeDate } from '../dates';
import { ArrowUpIcon, BinIcon, PencilIcon } from '../components/icons';
import DatePicker from '../components/DatePicker';
import SecurityLookupDialog from '../components/SecurityLookupDialog';
import { ConfirmDialog, FormError } from '../components/ui';
import { usePortfolios } from '../PortfolioContext';
import { portfolioLabel } from '../portfolios';

const TYPES: { value: TransactionType; label: string }[] = [
  { value: 'BUY', label: 'Buy' },
  { value: 'SELL', label: 'Sell' },
  { value: 'DEPOSIT', label: 'Deposit' },
  { value: 'WITHDRAWAL', label: 'Withdrawal' },
  { value: 'INTEREST', label: 'Interest' },
  { value: 'DIVIDEND', label: 'Dividend' },
  { value: 'FX', label: 'FX' },
  { value: 'TRANSFER_INTERNAL_CASH', label: 'Internal Cash Transfer' },
  { value: 'TRANSFER_INTERNAL_HOLDING', label: 'Internal Holding Transfer' },
  { value: 'TRANSFER_IN', label: 'Transfer In' },
  { value: 'TRANSFER_OUT', label: 'Transfer Out' },
];

type TradeField = 'quantity' | 'price' | 'amount';

type Tab = 'trade' | 'cash' | 'transfer' | 'dividend';

type FxField = 'rate' | 'from' | 'to';

const TABS: { value: Tab; label: string }[] = [
  { value: 'trade', label: 'Trade' },
  { value: 'cash', label: 'Cash' },
  { value: 'transfer', label: 'Transfer' },
  { value: 'dividend', label: 'Dividend' },
];

/** The value of the Security drop-down's entry that opens the security lookup. */
const NEW_SECURITY = 'new';

/** The default settlement date: the date itself for cash and transfers, 2 working days later for a trade, dividend or FX. */
function defaultSettlement(date: string, tab: Tab, fx: boolean): string {
  return !fx && (tab === 'cash' || tab === 'transfer') ? date : addWorkingDays(date, 2);
}

const TRADE_FIELDS: TradeField[] = ['quantity', 'price', 'amount'];

const NUMBER_RE = /^\d+(\.\d+)?$/;

/** A number with at most 6 decimal places, without trailing zeros. */
function trimmed(n: number): string {
  return n.toFixed(6).replace(/\.?0+$/, '');
}

/** The trade field that is not given, worked out from the other two ('' if they are not both usable). */
function derive(field: TradeField, given: Record<TradeField, string>, minorUnits: number): string {
  const num = (f: TradeField) => (NUMBER_RE.test(given[f].trim()) ? Number(given[f]) : null);
  const q = num('quantity');
  const p = num('price');
  const a = num('amount');
  if (field === 'amount') return q !== null && p !== null ? (q * p).toFixed(minorUnits) : '';
  if (field === 'quantity') return a !== null && p !== null && p > 0 ? trimmed(a / p) : '';
  return a !== null && q !== null && q > 0 ? trimmed(a / q) : '';
}

const FX_FIELDS: FxField[] = ['rate', 'from', 'to'];
/** up to 14 integer and 10 decimal digits */
const RATE_RE = /^\d{1,14}(\.\d{1,10})?$/;

/** A rate with at most 10 decimal places, without trailing zeros. */
const rateString = (n: number) => n.toFixed(10).replace(/\.?0+$/, '');

/** The FX field that is not given, worked out from the other two: to = from x rate ('' if they are not both usable). */
function deriveFx(field: FxField, given: Record<FxField, string>, fromUnits: number, toUnits: number): string {
  const num = (f: FxField) => (NUMBER_RE.test(given[f].trim()) ? Number(given[f]) : null);
  const rate = num('rate');
  const from = num('from');
  const to = num('to');
  if (field === 'to') return from !== null && rate !== null ? (from * rate).toFixed(toUnits) : '';
  if (field === 'from') return to !== null && rate !== null && rate > 0 ? (to / rate).toFixed(fromUnits) : '';
  return to !== null && from !== null && from > 0 ? rateString(to / from) : '';
}

const typeLabel = (t: TransactionType) => TYPES.find((x) => x.value === t)?.label ?? t;
const isTrade = (t: TransactionType) => t === 'BUY' || t === 'SELL';
/** A holding brought in from, or sent out to, outside the portfolios: entered like a buy or sell, but with no cash. */
const isExternalTransfer = (t: TransactionType) => t === 'TRANSFER_IN' || t === 'TRANSFER_OUT';
/** The types entered with a security, a quantity and a price. */
const isQuantityType = (t: TransactionType) => isTrade(t) || isExternalTransfer(t);
/** The types that take quantity out of the portfolio. */
const isOutgoing = (t: TransactionType) => t === 'SELL' || t === 'TRANSFER_OUT';

/** The tab a transaction type is entered on. */
const tabOf = (t: TransactionType): Tab =>
  (t === 'BUY' || t === 'SELL' ? 'trade' : t === 'DIVIDEND' ? 'dividend' : t.startsWith('TRANSFER') ? 'transfer' : 'cash');

// the API accepts up to 14 (quantity, price) or 15 (amount) integer digits and 6 or 4 decimal digits
const QUANTITY_RE = /^\d{1,14}(\.\d{1,6})?$/;
const AMOUNT_RE = /^\d{1,15}(\.\d{1,4})?$/;

/** Today's date in the browser's time zone, as yyyy-mm-dd. */
function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

function fixed(n: number, digits: number, signed = false): string {
  return n.toLocaleString(undefined, {
    minimumFractionDigits: digits, maximumFractionDigits: digits, ...(signed ? { signDisplay: 'exceptZero' } : {}),
  });
}

export default function TransactionsPage() {
  const { portfolios, error: portfoliosError, entries, childrenOf, selected } = usePortfolios();
  const [securities, setSecurities] = useState<Security[] | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);

  // the form
  const [tab, setTab] = useState<Tab>('trade');
  const [type, setType] = useState<TransactionType>('BUY');
  const [date, setDate] = useState(today);
  const [settlementDate, setSettlementDate] = useState('');
  /** true once the user has set the settlement date (or cleared it), so it no longer follows the date */
  const [settlementTyped, setSettlementTyped] = useState(false);
  const [securityId, setSecurityId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [price, setPrice] = useState('');
  /** true once the user has typed a price, which is then never replaced by a suggested one */
  const [priceTyped, setPriceTyped] = useState(false);
  const [suggestion, setSuggestion] = useState<SuggestedPrice | null>(null);
  const [cashCurrency, setCashCurrency] = useState('');
  /** the portfolio a transfer goes to */
  const [toPortfolioId, setToPortfolioId] = useState('');
  /** the cash in the chosen currency on the chosen date, for a transfer: null until known */
  const [available, setAvailable] = useState<number | null>(null);
  /** a sale: the quantity held of each security on the chosen date; null until known */
  const [held, setHeld] = useState<Map<number, number> | null>(null);
  const [amountText, setAmountText] = useState('');
  /** the amount of a trade, as typed (a cash amount is amountText) */
  const [tradeAmount, setTradeAmount] = useState('');
  /** the trade fields the user edited last, the most recent last (at most 2); the third is worked out from them */
  /** bumped to look the suggested price up again (after a transaction is recorded) */
  const [suggestAgain, setSuggestAgain] = useState(0);
  const [edited, setEdited] = useState<TradeField[]>([]);
  // FX: the currency sold is cashCurrency, and the rate is units bought per unit sold
  const [toCurrency, setToCurrency] = useState('');
  const [fxTyped, setFxTyped] = useState<Record<FxField, string>>({ rate: '', from: '', to: '' });
  /** the FX fields the user edited last, the most recent last (at most 2); the third is worked out from them */
  const [fxEdited, setFxEdited] = useState<FxField[]>([]);
  /** the day the looked-up rate is for; null if none has been found */
  const [quoteDate, setQuoteDate] = useState<string | null>(null);
  const [quoteStatus, setQuoteStatus] = useState<'loading' | 'failed' | null>(null);
  const [reference, setReference] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  /** the transaction being edited in the form, if any */
  const [editing, setEditing] = useState<TransactionItem | null>(null);
  const [lookingUp, setLookingUp] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState<TransactionItem | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  // the list
  const [list, setList] = useState<TransactionList | null>(null);
  const [listCurrency, setListCurrency] = useState<string | undefined>(undefined);
  const [listError, setListError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);
  /** the portfolio's current cash balance in each currency */
  const [cashBalances, setCashBalances] = useState<Map<string, number>>(new Map());

  useEffect(() => {
    const failed = (what: string) => (e: unknown) => setLoadError(e instanceof Error ? e.message : `Could not load ${what}.`);
    api.listSecurities().then(setSecurities).catch(failed('securities'));
    api.listCurrencies().then(setCurrencies).catch(failed('currencies'));
  }, []);

  // transactions belong to the portfolios that hold securities: those with no sub-portfolios
  const hasSubPortfolios = selected !== null && childrenOf.has(selected.id);
  // the top-level "All" portfolio (the one with no parent) cannot have transactions added to it directly
  const isAll = selected !== null && selected.parentId === null;
  const portfolioId = selected !== null && !hasSubPortfolios && !isAll ? selected.id : null;

  // another portfolio has been chosen in the nav bar
  useEffect(() => {
    setList(null);
    setListCurrency(undefined);
    setNotice(null);
    setEditing(null);
    setActionError(null);
  }, [portfolioId]);

  useEffect(() => {
    if (portfolioId === null) return;
    let stale = false;
    setListError(null);
    api.listTransactions(portfolioId, listCurrency)
      .then((l) => { if (!stale) setList(l); })
      .catch((e) => { if (!stale) setListError(e instanceof Error ? e.message : 'Could not load transactions.'); });
    return () => { stale = true; };
  }, [portfolioId, listCurrency, reload]);

  const trade = isQuantityType(type);   // a buy, sell, transfer in or transfer out
  const dividend = type === 'DIVIDEND';
  const holdingTransfer = type === 'TRANSFER_INTERNAL_HOLDING';
  const cashTransfer = type === 'TRANSFER_INTERNAL_CASH';
  const internalTransfer = holdingTransfer || cashTransfer;
  const fx = type === 'FX';

  // the cash balances, reloaded when a transaction has been recorded, edited or deleted
  useEffect(() => {
    setCashBalances(new Map());
    if (portfolioId === null) return;
    let stale = false;
    api.getCashBalances(portfolioId)
      .then((c) => {
        if (stale) return;
        const totals = new Map<string, number>();
        for (const b of c.balances) totals.set(b.currency, (totals.get(b.currency) ?? 0) + b.amount);
        setCashBalances(totals);
      })
      .catch(() => { /* the balance is only a hint */ });
    return () => { stale = true; };
  }, [portfolioId, reload]);

  // the settlement date defaults to 2 working days after a trade, and to the date itself for cash
  useEffect(() => {
    if (editing || settlementTyped || !date) return;
    setSettlementDate(defaultSettlement(date, tab, fx));
  }, [editing, settlementTyped, settlementDate, date, tab, fx]);

  /** The user changes the date: the settlement date goes back to its default for the new date. */
  function changeDate(value: string) {
    setDate(value);
    setSettlementTyped(false);
    if (value) setSettlementDate(defaultSettlement(value, tab, fx));
  }

  // a new trade: fill in the price of the chosen security on the date whenever either changes
  useEffect(() => {
    setSuggestion(null);
    if (editing || !trade || !securityId || !date) return;
    let stale = false;
    api.getSuggestedPrice(Number(securityId), date)
      .then((s) => {
        if (stale) return;
        setSuggestion(s);
        setPrice(String(s.price));
        setPriceTyped(false);
        // the suggested price is one of the givens again: keep the quantity (else the latest other field)
        setEdited((prev) => {
          const rest = prev.filter((f) => f !== 'price');
          return rest.includes('quantity') ? ['quantity'] : rest.slice(-1);
        });
      })
      .catch(() => { /* no suggestion: the price is entered by hand */ });
    return () => { stale = true; };
  }, [editing, trade, securityId, date, suggestAgain]);
  const security = trade || dividend || holdingTransfer ? securities?.find((s) => String(s.id) === securityId) ?? null : null;
  // a deposit or withdrawal is in the chosen currency, by default the one being listed
  const depositCurrency = cashCurrency || list?.currency || '';
  const currency = trade || dividend || holdingTransfer ? security?.currency ?? '' : depositCurrency;
  const minorUnits = currencies.find((c) => c.code === currency)?.minorUnits ?? 2;

  // a new FX trade: look the rate up whenever the currencies or the date change (an edited one, only if they do)
  useEffect(() => {
    setQuoteDate(null);
    setQuoteStatus(null);
    if (!fx || !depositCurrency || !toCurrency || depositCurrency === toCurrency || !date) return;
    if (editing?.fx && editing.fx.fromCurrency === depositCurrency && editing.fx.toCurrency === toCurrency && editing.date === date) return;
    let stale = false;
    setQuoteStatus('loading');
    // a rate for other currencies or another day no longer applies
    setFxTyped((t) => ({ ...t, rate: '' }));
    api.getFxQuote(depositCurrency, toCurrency, date)
      .then((q) => {
        if (stale) return;
        setQuoteStatus(null);
        setQuoteDate(q.rateDate);
        setFxTyped((t) => ({ ...t, rate: rateString(q.rate) }));
        // the looked-up rate is one of the givens: keep the amount sold (else the amount bought)
        setFxEdited((prev) => {
          const amounts = prev.filter((f) => f !== 'rate');
          return amounts.includes('from') ? ['from', 'rate'] : amounts.length ? [amounts[amounts.length - 1], 'rate'] : ['rate'];
        });
      })
      .catch(() => { if (!stale) setQuoteStatus('failed'); });
    return () => { stale = true; };
  }, [editing, fx, depositCurrency, toCurrency, date, suggestAgain]);

  const toMinorUnits = currencies.find((c) => c.code === toCurrency)?.minorUnits ?? 2;
  const fxDerived = fxEdited.length === 2 ? FX_FIELDS.find((f) => !fxEdited.includes(f)) ?? null : null;
  const fxValues = { ...fxTyped };
  if (fxDerived) fxValues[fxDerived] = deriveFx(fxDerived, fxTyped, minorUnits, toMinorUnits);

  /** The user edits an FX field: it becomes one of the two givens. */
  function editFx(field: FxField, value: string) {
    // keep what is showing, so that the other given does not change under the user
    setFxTyped({ ...fxValues, [field]: value });
    setFxEdited((prev) => {
      // on a trade being edited all three are stored: the rate is kept for an amount, the amount sold for a rate
      const base: FxField[] = prev.length ? prev : editing ? [field === 'rate' ? 'from' : 'rate'] : [];
      return [...base.filter((f) => f !== field), field].slice(-2);
    });
  }

  /** What is wrong with an FX trade, or null. */
  function fxProblem(): string | null {
    if (!depositCurrency || !toCurrency) return 'Choose the two currencies.';
    if (depositCurrency === toCurrency) return 'Choose two different currencies.';
    if (!RATE_RE.test(fxValues.rate.trim()) || Number(fxValues.rate) <= 0) return 'Enter a rate greater than zero (up to 10 decimal places).';
    for (const [text, code, units] of [[fxValues.from, depositCurrency, minorUnits], [fxValues.to, toCurrency, toMinorUnits]] as const) {
      if (!AMOUNT_RE.test(text.trim()) || Number(text) <= 0) return `Enter the ${code} amount.`;
      if ((text.trim().split('.')[1]?.length ?? 0) > units) return `${code} amounts allow up to ${units} decimal places.`;
    }
    return null;
  }

  // a sale: what is held of each security on the date, reloaded when the type or the date changes
  const selling = isOutgoing(type);   // a sale or a transfer out
  /** the form chooses from what is held on the date: a sale or the transfer of a holding */
  const needsHeld = selling || holdingTransfer;
  useEffect(() => {
    setHeld(null);
    if (portfolioId === null || !needsHeld || !date) return;
    let stale = false;
    api.listHoldings(portfolioId, date)
      .then((rows) => {
        if (stale) return;
        const quantities = new Map<number, number>();
        for (const h of rows) quantities.set(h.securityId, (quantities.get(h.securityId) ?? 0) + h.quantity);
        setHeld(quantities);
      })
      .catch(() => setHeld(new Map()));
    return () => { stale = true; };
  }, [portfolioId, needsHeld, date, reload]);

  /** The quantity of a security that could be sold: what is held, without the transaction being edited. */
  function heldOf(id: number): number {
    const own = editing !== null && editing.securityId === id && editing.quantity !== null && editing.date <= date
      ? editing.quantity : 0;
    return (held?.get(id) ?? 0) - own;
  }
  const availableQuantity = heldOf(Number(securityId));
  /** the securities that can be sold on the date (null until known, or when not selling) */
  const sellable = needsHeld && held !== null ? (securities ?? []).filter((s) => heldOf(s.id) > 0) : null;

  // a security that is no longer held on the date is no longer chosen
  useEffect(() => {
    if (!needsHeld || held === null || editing || !securityId || heldOf(Number(securityId)) > 0) return;
    setSecurityId('');
    setPriceTyped(false);
    setPrice('');
  }, [needsHeld, held, securityId, editing, date]);

  // a transfer or withdrawal: the cash this portfolio has in the chosen currency on the chosen date
  useEffect(() => {
    setAvailable(null);
    if (portfolioId === null || !(cashTransfer || type === 'WITHDRAWAL' || fx) || !depositCurrency || !date) return;
    let stale = false;
    api.getCashBalances(portfolioId, date)
      .then((c) => {
        if (stale) return;
        const balance = c.balances.filter((b) => b.currency === depositCurrency).reduce((n, b) => n + b.amount, 0);
        // the edited transaction counts in the balance only if it is dated on or before the date asked about
        let own = 0;
        if (editing !== null && editing.date <= date) {
          if (editing.fx) {
            own = editing.fx.fromCurrency === depositCurrency ? -editing.fx.fromAmount
              : editing.fx.toCurrency === depositCurrency ? editing.fx.toAmount : 0;
          } else if (editing.currency.trim() === depositCurrency) own = editing.amount;
        }
        setAvailable(balance - own);
      })
      .catch(() => { /* the balance is only a hint */ });
    return () => { stale = true; };
  }, [portfolioId, cashTransfer, fx, type, depositCurrency, date, reload, editing]);

  // Quantity, price and amount of a trade: given two of them, the third is worked out. The two the user edited last
  // are the givens; a suggested price counts as one while the user has edited at most one other field.
  const givens: TradeField[] = edited.length < 2 && !edited.includes('price') && price.trim() !== '' && !priceTyped
    ? [...edited, 'price'] : edited;
  const derived = givens.length === 2 ? TRADE_FIELDS.find((f) => !givens.includes(f)) ?? null : null;
  const typed = { quantity, price, amount: tradeAmount };
  const effective = { ...typed };
  if (derived) effective[derived] = derive(derived, typed, minorUnits);
  const effQuantity = effective.quantity;
  const effPrice = effective.price;

  const quantityOk = QUANTITY_RE.test(effQuantity.trim()) && Number(effQuantity) > 0;
  const priceOk = QUANTITY_RE.test(effPrice.trim());
  // for a buy or sell the amount is the value of the trade
  const tradeValue = AMOUNT_RE.test(effective.amount.trim()) ? Number(effective.amount) : null;
  const amount = trade ? effective.amount : amountText;

  /** The user edits a trade field: it becomes one of the two givens. */
  function editTradeField(field: TradeField, value: string) {
    if (field === 'quantity') setQuantity(value);
    else if (field === 'price') { setPrice(value); setPriceTyped(true); }
    else setTradeAmount(value);
    setEdited((prev) => [...prev.filter((f) => f !== field), field].slice(-2));
  }

  /** What is wrong with the form, or null. */
  function problem(): string | null {
    if (portfolioId === null) return 'Choose a portfolio.';
    if (!date) return 'Enter the date.';
    if (settlementDate && settlementDate < date) return 'The settlement date cannot be before the date.';
    if (trade) {
      if (!security) return 'Choose a security.';
      if (!security.currency) return 'This security has no currency, so it cannot be traded.';
      if (!quantityOk) return 'Enter a quantity greater than zero (up to 6 decimal places).';
      if (!priceOk) return 'Enter a price of zero or more (up to 6 decimal places).';
      if (!AMOUNT_RE.test(effective.amount.trim())) return 'Enter the amount of the trade.';
      return null;
    }
    if (fx) return fxProblem();
    if (internalTransfer && !toPortfolioId) return 'Choose the portfolio to transfer to.';
    if (holdingTransfer) return security && heldOf(security.id) > 0 ? null : 'Choose the holding to transfer.';
    if (dividend) {
      if (!security) return 'Choose a security.';
      if (!security.currency) return 'This security has no currency, so a dividend cannot be paid in cash.';
    } else if (!depositCurrency) {
      return 'Choose a currency.';
    }
    if (!AMOUNT_RE.test(amountText.trim()) || Number(amountText) <= 0) return 'Enter an amount greater than zero.';
    const decimals = amountText.trim().split('.')[1]?.length ?? 0;
    if (decimals > minorUnits) {
      return `${currency} amounts allow ${minorUnits === 0 ? 'whole numbers only'
        : `up to ${minorUnits} decimal place${minorUnits === 1 ? '' : 's'}`}.`;
    }
    return null;
  }

  function clearForm() {
    setQuantity('');
    setPrice('');
    setPriceTyped(false);
    setTradeAmount('');
    setEdited([]);
    setSuggestAgain((n) => n + 1);
    setAmountText('');
    setReference('');
    setSettlementDate('');
    setSettlementTyped(false);
    setCashCurrency('');
    setToPortfolioId('');
    clearFx();
  }

  function clearFx() {
    setToCurrency('');
    setFxTyped({ rate: '', from: '', to: '' });
    setFxEdited([]);
  }

  function chooseTab(next: Tab) {
    setTab(next);
    setType(next === 'cash' ? 'DEPOSIT' : next === 'dividend' ? 'DIVIDEND' : next === 'transfer' ? 'TRANSFER_INTERNAL_CASH' : 'BUY');   // the first type of the tab
    setError(null);
    setNotice(null);
  }

  function startEdit(t: TransactionItem) {
    setEditing(t);
    setTab(tabOf(t.type));
    setType(t.type);
    setDate(t.date);
    setSettlementDate(t.settlementDate ?? '');
    setSettlementTyped(true);
    setSecurityId(t.securityId === null ? '' : String(t.securityId));
    setQuantity(t.quantity === null ? '' : String(Math.abs(t.quantity)));
    setPrice(t.price === null ? '' : String(t.price));
    setPriceTyped(true);
    setTradeAmount('');
    setEdited(['quantity', 'price']);   // the amount follows from them
    setCashCurrency(t.fx?.fromCurrency ?? t.currency);
    setToCurrency(t.fx?.toCurrency ?? '');
    setFxTyped(t.fx
      ? { rate: t.price === null ? '' : rateString(t.price), from: String(t.fx.fromAmount), to: String(t.fx.toAmount) }
      : { rate: '', from: '', to: '' });
    setFxEdited([]);
    setAmountText(String(Math.abs(t.amount)));
    setReference(t.reference ?? '');
    setError(null);
    setNotice(null);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function cancelEdit() {
    setEditing(null);
    setDate(today());
    clearForm();
    setSecurityId('');
    setError(null);
  }

  async function onDelete(t: TransactionItem) {
    setConfirmDelete(null);
    if (portfolioId === null) return;
    setActionError(null);
    try {
      await api.deleteTransaction(portfolioId, t.id);
      if (editing?.id === t.id) cancelEdit();
      if (list?.transactions.length === 1) setListCurrency(undefined);   // that was the last one in this currency
      setReload((n) => n + 1);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Could not delete the transaction.');
    }
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const message = problem();
    if (message || portfolioId === null) return setError(message);

    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      if (fx) {
        const input = {
          date,
          settlementDate: settlementDate || null,
          fromCurrency: depositCurrency,
          toCurrency,
          rate: Number(Number(fxValues.rate).toFixed(10)),
          fromAmount: Number(fxValues.from),
          toAmount: Number(fxValues.to),
          reference: reference.trim() || null,
        };
        if (editing) {
          await api.updateFxTrade(portfolioId, editing.id, input);
          setEditing(null);
          setDate(today());
        } else {
          await api.createFxTrade(portfolioId, input);
        }
        setNotice(editing ? 'Transaction updated.' : 'FX recorded.');
        clearForm();
        setListCurrency(depositCurrency);
        setReload((n) => n + 1);
        return;
      }
      if (editing) {
        await api.updateTransaction(portfolioId, editing.id, {
          date,
          settlementDate: settlementDate || null,
          reference: reference.trim() || null,
          ...(trade
            ? { quantity: isOutgoing(type) ? -Number(effQuantity) : Number(effQuantity), price: Number(effPrice) }
            : dividend
              ? { amount: Number(amountText) }
              : { amount: type === 'WITHDRAWAL' ? -Number(amountText) : Number(amountText), currency: depositCurrency }),
        });
        setEditing(null);
        setDate(today());
        clearForm();
        setSecurityId('');
        setNotice('Transaction updated.');
        setListCurrency(currency);
        setReload((n) => n + 1);
        return;
      }
      if (trade) {
        await api.createTrade({
          portfolioId,
          securityId: security!.id,
          date,
          settlementDate: settlementDate || null,
          quantity: isOutgoing(type) ? -Number(effQuantity) : Number(effQuantity),
          price: Number(effPrice),
          description: null,
          reference: reference.trim() || null,
          ...(isExternalTransfer(type) ? { type } : {}),
        });
      } else if (holdingTransfer) {
        await api.createHoldingTransfer({
          fromPortfolioId: portfolioId,
          toPortfolioId: Number(toPortfolioId),
          securityId: security!.id,
          date,
          settlementDate: settlementDate || null,
          reference: reference.trim() || null,
        });
      } else if (cashTransfer) {
        await api.createTransfer({
          fromPortfolioId: portfolioId,
          toPortfolioId: Number(toPortfolioId),
          currency: depositCurrency,
          date,
          settlementDate: settlementDate || null,
          amount: Number(amountText),
          reference: reference.trim() || null,
        });
      } else if (dividend) {
        await api.createDividend({
          portfolioId,
          securityId: security!.id,
          date,
          settlementDate: settlementDate || null,
          amount: Number(amountText),
          reference: reference.trim() || null,
        });
      } else {
        await api.createCashTransaction({
          portfolioId,
          date,
          settlementDate: settlementDate || null,
          amount: type === 'WITHDRAWAL' ? -Number(amountText) : Number(amountText),
          currency: depositCurrency,
          reference: reference.trim() || null,
          ...(type === 'INTEREST' ? { type } : {}),
        });
      }
      setNotice(holdingTransfer ? 'Holding transfer recorded.' : `${typeLabel(type)} recorded.`);
      clearForm();
      setListCurrency(currency);   // show the currency just used
      setReload((n) => n + 1);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not record the transaction.');
    } finally {
      setBusy(false);
    }
  }

  const listDigits = currencies.find((c) => c.code === list?.currency)?.minorUnits ?? 2;
  const ready = portfolios !== null && securities !== null;

  const quantityText = (t: TransactionItem) =>
    t.quantity === null ? '' : Math.abs(t.quantity).toLocaleString(undefined, { maximumFractionDigits: 6 });
  const priceText = (t: TransactionItem) =>
    t.price === null ? '' : t.price.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: t.fx ? 10 : 6 });
  /** The security of a transaction, or the currencies of an FX trade. */
  const subject = (t: TransactionItem) => (t.fx ? `${t.fx.fromCurrency} → ${t.fx.toCurrency}` : t.securityName ?? '');

  /** The edit and delete buttons of a transaction, in the table and on the cards. */
  const rowActions = (t: TransactionItem) => (
    <span className="tree-actions">
      {/* a transfer between portfolios cannot be edited, only deleted (which removes both of its legs) */}
      {!t.type.startsWith('TRANSFER_INTERNAL') && (
        <button type="button" className="icon-btn" onClick={() => startEdit(t)}
                title="Edit transaction" aria-label={`Edit the ${typeLabel(t.type)} of ${localeDate(t.date)}`}>
          <PencilIcon />
        </button>
      )}
      <button type="button" className="icon-btn danger"
              onClick={() => { setActionError(null); setConfirmDelete(t); }}
              title="Delete transaction" aria-label={`Delete the ${typeLabel(t.type)} of ${localeDate(t.date)}`}>
        <BinIcon />
      </button>
    </span>
  );

  // When a transaction is being edited, its own effect on cash is taken out of the balances, so that "available" is
  // what there would be without it (a withdrawal of 200 from 500 leaves 300; editing it shows 500 again).
  const ownEffect = editing !== null && editing.currency.trim() === currency ? editing.amount : 0;
  const cashBalance = (cashBalances.get(currency) ?? 0) - ownEffect;

  // the portfolios a transfer can go to: those that hold cash (no sub-portfolios), other than this one
  const transferTargets = entries.filter((e) => !childrenOf.has(e.portfolio.id) && e.portfolio.id !== portfolioId);

  /** The up arrow of an Available hint: puts the whole available amount in the field. */
  const allLink = (fill: () => void) => (
    <>
      {' '}
      <button type="button" className="link-btn arrow-btn" onClick={() => { fill(); setError(null); }}
              title="Use the whole available amount" aria-label="Use the whole available amount">
        <ArrowUpIcon size={14} />
      </button>
    </>
  );

  const noneHeld = sellable !== null && sellable.length === 0;
  const securityField = (
    <div className="field">
      <label htmlFor="tx-security">Security</label>
      <select id="tx-security" value={securityId} disabled={editing !== null || noneHeld}
              onChange={(e) => {
                if (e.target.value === NEW_SECURITY) return setLookingUp(true);
                setSecurityId(e.target.value);
                setPriceTyped(false);
                setPrice('');
              }}>
        {!editing && !selling && <option value={NEW_SECURITY}>New…</option>}
        <option value="" disabled hidden>{noneHeld ? 'No Securities Held' : 'Choose a security…'}</option>
        {(sellable ?? (securities ?? []).filter((s) => s.active || String(s.id) === securityId)).map((s) => (
          <option key={s.id} value={s.id}>
            {s.name}{s.identifiers.symbol ? ` (${s.identifiers.symbol})` : ''}
          </option>
        ))}
      </select>
      {(securities ?? []).length === 0 && (
        <p className="muted">Your watchlist is empty. <Link to="/securities">Add a security</Link> first.</p>
      )}
    </div>
  );

  /** Chooses the portfolio to transfer to and defaults the reference to "<from> to <to>" (unless one was typed). */
  function chooseToPortfolio(id: string) {
    const nameOf = (pid: string) => transferTargets.find((e) => String(e.portfolio.id) === pid)?.portfolio.name;
    const text = (pid: string) => `${selected?.name ?? ''} to ${nameOf(pid) ?? ''}`;
    if (reference === '' || reference === text(toPortfolioId)) {
      setReference(text(id));
    }
    setToPortfolioId(id);
  }

  const toPortfolioField = (
    <div className="field">
      <label htmlFor="tx-to-portfolio">To Portfolio</label>
      <select id="tx-to-portfolio" value={toPortfolioId} onChange={(e) => chooseToPortfolio(e.target.value)}>
        <option value="" disabled hidden>Choose a portfolio…</option>
        {transferTargets.map((e) => <option key={e.portfolio.id} value={e.portfolio.id}>{portfolioLabel(e)}</option>)}
      </select>
      {transferTargets.length === 0 && <p className="muted">There is no other portfolio to transfer to.</p>}
    </div>
  );

  /** The holding to transfer: a security held in this portfolio on the date, with the quantity held. */
  const holdingField = (
    <div className="field">
      <label htmlFor="tx-holding">Holding</label>
      <select id="tx-holding" value={securityId} disabled={sellable !== null && sellable.length === 0}
              onChange={(e) => setSecurityId(e.target.value)}>
        <option value="" disabled hidden>
          {sellable === null ? 'Loading…' : sellable.length === 0 ? 'No Holdings' : 'Choose a holding…'}
        </option>
        {(sellable ?? []).map((s) => (
          <option key={s.id} value={s.id}>
            {s.name} — {heldOf(s.id).toLocaleString(undefined, { maximumFractionDigits: 6 })}
          </option>
        ))}
      </select>
      <p className="muted">The whole holding held on the date is transferred.</p>
    </div>
  );

  const currencyField = (
    <div className="field">
      <label htmlFor="tx-currency">Currency</label>
      {trade ? (
        <input id="tx-currency" value={currency} readOnly placeholder="From the security" />
      ) : (
        <select id="tx-currency" value={depositCurrency} onChange={(e) => setCashCurrency(e.target.value)}>
          <option value="">Choose a currency…</option>
          {currencies.map((c) => <option key={c.code} value={c.code}>{c.code} — {c.name}</option>)}
        </select>
      )}
    </div>
  );

  const amountField = (
    <div className="field">
      <label htmlFor="tx-amount">Amount{dividend && currency ? ` (${currency})` : ''}</label>
      <input id="tx-amount" value={amount} inputMode="decimal" maxLength={21} placeholder="0.00"
             onChange={(e) => (trade ? editTradeField('amount', e.target.value) : setAmountText(e.target.value))} />
      {type === 'BUY' && tradeValue !== null && currency && (
        <p className={cashBalance < tradeValue ? 'muted loss' : 'muted'}>
          Available: {fixed(cashBalance, minorUnits)} {currency}
          {cashBalance > 0 && allLink(() => editTradeField('amount', cashBalance.toFixed(minorUnits)))}
        </p>
      )}
      {(cashTransfer || type === 'WITHDRAWAL') && depositCurrency && date && available !== null && (
        <p className={AMOUNT_RE.test(amountText.trim()) && Number(amountText) > available ? 'muted loss' : 'muted'}>
          Available: {fixed(available, minorUnits)} {depositCurrency}
          {available > 0 && allLink(() => setAmountText(available.toFixed(minorUnits)))}
        </p>
      )}
    </div>
  );

  const fxCurrencyField = (id: string, label: string, value: string, onChange: (code: string) => void, without = '') => (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">Choose a currency…</option>
        {currencies.filter((c) => c.code !== without).map((c) => <option key={c.code} value={c.code}>{c.code} — {c.name}</option>)}
      </select>
    </div>
  );

  const fxInput = (field: FxField, label: string) => (
    <div className="field">
      <label htmlFor={`tx-fx-${field}`}>{label}</label>
      <input id={`tx-fx-${field}`} value={fxValues[field]} inputMode="decimal" maxLength={25}
             placeholder={field === 'rate' && quoteStatus === 'loading' ? 'Looking up…' : '0.00'}
             onChange={(e) => editFx(field, e.target.value)} />
      {field === 'rate' && quoteStatus === 'failed' && <p className="muted">No rate found: enter it, or both amounts.</p>}
      {field === 'rate' && quoteDate && fxDerived !== 'rate' && !fxEdited.slice(-1).includes('rate') && (
        <p className="muted">Yahoo rate of {localeDate(quoteDate)}</p>
      )}
      {field === 'from' && depositCurrency && date && available !== null && (
        <p className={Number(fxValues.from) > available ? 'muted loss' : 'muted'}>
          Available: {fixed(available, minorUnits)} {depositCurrency}
          {available > 0 && allLink(() => editFx('from', available.toFixed(minorUnits)))}
        </p>
      )}
    </div>
  );

  return (
    <main className="page">
      <h1>Transactions</h1>
      <FormError message={loadError ?? portfoliosError} />
      {!loadError && !ready && <p className="muted">Loading…</p>}
      {ready && portfolios.length === 0 && (
        <p className="muted">
          You have no portfolios to record transactions in. <Link to="/portfolios">Create one</Link> first.
        </p>
      )}
      {ready && isAll && (
        <p className="muted">
          Transactions cannot be added directly to the <strong>{selected.name}</strong> portfolio. Choose another
          portfolio from the Portfolio drop-down above.
        </p>
      )}
      {ready && selected !== null && !isAll && hasSubPortfolios && (
        <p className="muted">
          <strong>{selected.name}</strong> has sub-portfolios. Transactions are recorded in a portfolio with no
          sub-portfolios: choose one from the Portfolio drop-down above.
        </p>
      )}

      {ready && portfolioId !== null && (
        <section className="panel-card" aria-labelledby="cash-balances-heading">
          <h2 id="cash-balances-heading">Cash Balances</h2>
          {cashBalances.size === 0 ? (
            <p className="muted">No cash balances.</p>
          ) : (
            <dl className="cash-balances">
              {[...cashBalances].sort(([x], [y]) => x.localeCompare(y)).map(([code, amount]) => (
                <div key={code}>
                  <dt>{code}</dt>
                  <dd>{fixed(amount, currencies.find((c) => c.code === code)?.minorUnits ?? 2)}</dd>
                </div>
              ))}
            </dl>
          )}
        </section>
      )}

      {ready && portfolioId !== null && (
        <form onSubmit={onSubmit} onChange={() => { setError(null); setNotice(null); }} className="panel-card">
          <h2>{editing ? 'Edit transaction' : `New transaction in ${selected?.name}`}</h2>
          <div className="tabs" role="tablist" aria-label="Transaction kind">
            {TABS.map((t) => (
              <button key={t.value} type="button" role="tab" id={`tab-${t.value}`} aria-selected={tab === t.value}
                      className={tab === t.value ? 'tab active' : 'tab'}
                      disabled={editing !== null && tab !== t.value}
                      onClick={() => chooseTab(t.value)}>
                {t.label}
              </button>
            ))}
          </div>
          <div role="tabpanel" aria-labelledby={`tab-${tab}`}>
          <div className="form-grid">
            <div className="field">
              <label htmlFor="tx-type">Transaction Type</label>
              <select id="tx-type" value={type} disabled={dividend || (editing !== null && tab === 'transfer')}
                      onChange={(e) => { setType(e.target.value as TransactionType); setError(null); }}>
                {TYPES.filter((t) => tabOf(t.value) === tab)
                  .map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
              </select>
            </div>

            {tab === 'cash' && !fx && currencyField}
            {internalTransfer && <>{toPortfolioField}{holdingTransfer ? holdingField : currencyField}</>}

            {dividend && securityField}

            <div className="field">
              <label htmlFor="tx-date">Date</label>
              <DatePicker id="tx-date" value={date} onChange={changeDate} />
            </div>

            {tab === 'cash' && !fx && amountField}

            <div className="field">
              <label htmlFor="tx-settlement">Settlement Date</label>
              <DatePicker id="tx-settlement" value={settlementDate} min={date}
                          onChange={(value) => { setSettlementDate(value); setSettlementTyped(true); }} />
            </div>

            {trade && securityField}

            {fx && (
              <>
                {fxCurrencyField('tx-fx-from-ccy', 'From Currency', depositCurrency, setCashCurrency)}
                {fxCurrencyField('tx-fx-to-ccy', 'To Currency', toCurrency, setToCurrency, depositCurrency)}
                {fxInput('rate', depositCurrency && toCurrency ? `Rate (${toCurrency} per 1 ${depositCurrency})` : 'Rate')}
                {fxInput('from', `${depositCurrency || 'From'} Amount`)}
                {fxInput('to', `${toCurrency || 'To'} Amount`)}
              </>
            )}

            {trade && (
              <>
                <div className="field">
                  <label htmlFor="tx-quantity">Quantity</label>
                  <input id="tx-quantity" value={effQuantity} inputMode="decimal" maxLength={21} placeholder="0"
                         onChange={(e) => editTradeField('quantity', e.target.value)} />
                  {selling && security && held !== null && (
                    <p className={quantityOk && Number(effQuantity) > availableQuantity ? 'muted loss' : 'muted'}>
                      Available: {availableQuantity.toLocaleString(undefined, { maximumFractionDigits: 6 })}
                      {availableQuantity > 0 && allLink(() => editTradeField('quantity', trimmed(availableQuantity)))}
                    </p>
                  )}
                </div>

                <div className="field">
                  <label htmlFor="tx-price">Price</label>
                  <input id="tx-price" value={effPrice}
                         title={suggestion && !priceTyped && !editing && derived !== 'price' ? `Indicative price on ${localeDate(suggestion.date)}` : undefined} inputMode="decimal" maxLength={21} placeholder="0.00"
                         onChange={(e) => editTradeField('price', e.target.value)} />
                  {security?.priceDivisor === 100 && (
                    <p className="muted">
                      Quoted in minor units (e.g. pence): enter the price in {security.currency} (e.g. pounds).
                    </p>
                  )}
                </div>
              </>
            )}

            {trade && <>{amountField}{currencyField}</>}
            {(dividend || cashTransfer) && amountField}

            <div className="field">
              <label htmlFor="tx-reference">Reference (optional)</label>
              <input id="tx-reference" value={reference} maxLength={100} onChange={(e) => setReference(e.target.value)} />
            </div>
          </div>

          <FormError message={error} />
          {notice && <p className="notice" role="status">{notice}</p>}
          <div className="inline-actions">
            <button className="btn form-submit" type="submit" disabled={busy}>
              {busy ? 'Please wait…' : editing ? 'Save changes' : 'Record transaction'}
            </button>
            {editing && (
              <button className="btn secondary form-submit" type="button" disabled={busy} onClick={cancelEdit}>
                Cancel
              </button>
            )}
          </div>
          </div>
        </form>
      )}

      {ready && portfolioId !== null && (
        <section>
          <div className="list-header">
            <h2>Transactions</h2>
            {list && list.currencies.length > 0 && (
              <div className="inline">
                <label htmlFor="list-currency">Currency</label>
                <select id="list-currency" value={list.currency ?? ''} onChange={(e) => setListCurrency(e.target.value)}>
                  {[...list.currencies].sort().map((code) => <option key={code} value={code}>{code}</option>)}
                </select>
              </div>
            )}
          </div>
          <FormError message={listError ?? actionError} />
          {!listError && list === null && <p className="muted">Loading…</p>}
          {list && list.transactions.length === 0 && <p className="muted">No Transactions</p>}
          {list && list.transactions.length > 0 && (
            <>
              {/* narrow screens show cards (see the stylesheet) instead of the table */}
              <div className="tx-cards">
                {list.transactions.map((t) => (
                  <article className="tx-card" key={t.id}>
                    <div className="tx-head">
                      <strong>{typeLabel(t.type)}</strong>
                      <span className="muted">{localeDate(t.date)}</span>
                    </div>
                    {subject(t) && <p className="tx-security">{subject(t)}</p>}
                    <dl className="tx-grid">
                      {t.quantity !== null && <div><dt>Quantity</dt><dd>{quantityText(t)}</dd></div>}
                      {t.price !== null && <div><dt>{t.fx ? 'Rate' : 'Price'}</dt><dd>{priceText(t)}</dd></div>}
                      <div><dt>Amount</dt><dd>{fixed(t.amount, listDigits, true)}</dd></div>
                      <div><dt>Balance</dt><dd>{fixed(t.runningBalance, listDigits)}</dd></div>
                    </dl>
                    <div className="tx-foot">
                      <div className="tx-meta muted">
                        {t.settlementDate && <div>Settles {localeDate(t.settlementDate)}</div>}
                        {t.reference && <div>Ref: {t.reference}</div>}
                      </div>
                      {rowActions(t)}
                    </div>
                  </article>
                ))}
              </div>
              <div className="table-scroll tx-table">
                <table className="holdings">
                  <thead>
                    <tr>
                      <th>Type</th>
                      <th>Date</th>
                      <th>Settlement Date</th>
                      <th>Security</th>
                      <th className="num">Quantity</th>
                      <th className="num">Price</th>
                      <th className="num">Amount</th>
                      <th>Reference</th>
                      <th className="num">Balance</th>
                      <th><span className="sr-only">Actions</span></th>
                    </tr>
                  </thead>
                  <tbody>
                    {list.transactions.map((t) => (
                      <tr key={t.id}>
                        <td>{typeLabel(t.type)}</td>
                        <td className="nowrap">{localeDate(t.date)}</td>
                        <td className="nowrap">{t.settlementDate ? localeDate(t.settlementDate) : ''}</td>
                        <td>{subject(t)}</td>
                        <td className="num">{quantityText(t)}</td>
                        <td className="num">{priceText(t)}</td>
                        <td className="num nowrap">{fixed(t.amount, listDigits, true)}</td>
                        <td>{t.reference ?? ''}</td>
                        <td className="num nowrap">{fixed(t.runningBalance, listDigits)}</td>
                        <td>{rowActions(t)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              {list.transactions.length >= 500 && <p className="muted">Showing the most recent 500 transactions.</p>}
            </>
          )}
        </section>
      )}

      {lookingUp && (
        <SecurityLookupDialog
          onClose={() => setLookingUp(false)}
          onPick={(id, created) => {
            if (created) setSecurities((prev) => [...(prev ?? []), created].sort((a, b) => a.name.localeCompare(b.name)));
            setSecurityId(String(id));
            setPriceTyped(false);
            setPrice('');
            setLookingUp(false);
          }}
        />
      )}

      <ConfirmDialog
        open={confirmDelete !== null}
        title="Delete transaction"
        confirmLabel="Delete"
        danger
        onConfirm={() => { if (confirmDelete !== null) void onDelete(confirmDelete); }}
        onCancel={() => setConfirmDelete(null)}
      >
        {confirmDelete && (
          <p>
            Delete the {typeLabel(confirmDelete.type).toLowerCase()} of {localeDate(confirmDelete.date)}
            {confirmDelete.securityName ? ` (${confirmDelete.securityName})` : ''}? Holdings and cash balances will
            be corrected. This cannot be undone.
          </p>
        )}
      </ConfirmDialog>
    </main>
  );
}
