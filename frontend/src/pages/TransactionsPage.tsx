import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  api, type Currency, type Portfolio, type Security, type TransactionList, type TransactionType,
} from '../api';
import { FormError } from '../components/ui';
import { getSelectedPortfolioId, hierarchy, indentedName, setSelectedPortfolioId } from '../portfolios';

const TYPES: { value: TransactionType; label: string }[] = [
  { value: 'BUY', label: 'Buy' },
  { value: 'SELL', label: 'Sell' },
  { value: 'DEPOSIT', label: 'Deposit' },
  { value: 'WITHDRAWAL', label: 'Withdrawal' },
];

const typeLabel = (t: TransactionType) => TYPES.find((x) => x.value === t)?.label ?? t;
const isTrade = (t: TransactionType) => t === 'BUY' || t === 'SELL';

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
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [securities, setSecurities] = useState<Security[] | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);

  // the form
  const [portfolioChoice, setPortfolioChoice] = useState<number | null>(getSelectedPortfolioId);
  const [type, setType] = useState<TransactionType>('BUY');
  const [date, setDate] = useState(today);
  const [settlementDate, setSettlementDate] = useState('');
  const [securityId, setSecurityId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [price, setPrice] = useState('');
  const [cashCurrency, setCashCurrency] = useState('');
  const [amountText, setAmountText] = useState('');
  const [reference, setReference] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  // the list
  const [list, setList] = useState<TransactionList | null>(null);
  const [listCurrency, setListCurrency] = useState<string | undefined>(undefined);
  const [listError, setListError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    const failed = (what: string) => (e: unknown) => setLoadError(e instanceof Error ? e.message : `Could not load ${what}.`);
    api.listPortfolios().then(setPortfolios).catch(failed('portfolios'));
    api.listSecurities().then(setSecurities).catch(failed('securities'));
    api.listCurrencies().then(setCurrencies).catch(failed('currencies'));
  }, []);

  const { entries, childrenOf } = useMemo(() => hierarchy(portfolios ?? []), [portfolios]);
  // transactions belong to the portfolios that hold securities: those with no sub-portfolios
  const leaves = entries.filter((e) => !childrenOf.has(e.portfolio.id));
  const portfolioId = (leaves.find((e) => e.portfolio.id === portfolioChoice) ?? leaves[0])?.portfolio.id ?? null;

  useEffect(() => {
    if (portfolioId === null) return;
    let stale = false;
    setListError(null);
    api.listTransactions(portfolioId, listCurrency)
      .then((l) => { if (!stale) setList(l); })
      .catch((e) => { if (!stale) setListError(e instanceof Error ? e.message : 'Could not load transactions.'); });
    return () => { stale = true; };
  }, [portfolioId, listCurrency, reload]);

  function choosePortfolio(id: number) {
    setPortfolioChoice(id);
    setSelectedPortfolioId(id);
    setList(null);
    setListCurrency(undefined);
    setNotice(null);
  }

  const trade = isTrade(type);
  const security = trade ? securities?.find((s) => String(s.id) === securityId) ?? null : null;
  // a deposit or withdrawal is in the chosen currency, by default the one being listed
  const depositCurrency = cashCurrency || list?.currency || '';
  const currency = trade ? security?.currency ?? '' : depositCurrency;
  const minorUnits = currencies.find((c) => c.code === currency)?.minorUnits ?? 2;

  const quantityOk = QUANTITY_RE.test(quantity.trim()) && Number(quantity) > 0;
  const priceOk = QUANTITY_RE.test(price.trim());
  // for a buy or sell the amount is the value of the trade, as the server will round it
  const tradeValue = quantityOk && priceOk && security?.currency ? Number(quantity) * Number(price) : null;
  const amount = trade ? (tradeValue === null ? '' : fixed(tradeValue, minorUnits)) : amountText;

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
      return null;
    }
    if (!depositCurrency) return 'Choose a currency.';
    if (!AMOUNT_RE.test(amountText.trim()) || Number(amountText) <= 0) return 'Enter an amount greater than zero.';
    const decimals = amountText.trim().split('.')[1]?.length ?? 0;
    if (decimals > minorUnits) {
      return `${depositCurrency} amounts allow ${minorUnits === 0 ? 'whole numbers only'
        : `up to ${minorUnits} decimal place${minorUnits === 1 ? '' : 's'}`}.`;
    }
    return null;
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const message = problem();
    if (message || portfolioId === null) return setError(message);

    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      if (trade) {
        await api.createTrade({
          portfolioId,
          securityId: security!.id,
          date,
          settlementDate: settlementDate || null,
          quantity: type === 'BUY' ? Number(quantity) : -Number(quantity),
          price: Number(price),
          description: null,
          reference: reference.trim() || null,
        });
      } else {
        await api.createCashTransaction({
          portfolioId,
          date,
          settlementDate: settlementDate || null,
          amount: type === 'DEPOSIT' ? Number(amountText) : -Number(amountText),
          currency: depositCurrency,
          reference: reference.trim() || null,
        });
      }
      setNotice(`${typeLabel(type)} recorded.`);
      setQuantity('');
      setPrice('');
      setAmountText('');
      setReference('');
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

  return (
    <main className="page">
      <h1>Transactions</h1>
      <FormError message={loadError} />
      {!loadError && !ready && <p className="muted">Loading…</p>}
      {ready && leaves.length === 0 && (
        <p className="muted">
          You have no portfolios to record transactions in. <Link to="/portfolios/manage">Create one</Link> first.
        </p>
      )}

      {ready && portfolioId !== null && (
        <form onSubmit={onSubmit} className="panel-card">
          <h2>New transaction</h2>
          <div className="form-grid">
            <div className="field">
              <label htmlFor="tx-portfolio">Portfolio</label>
              <select id="tx-portfolio" value={portfolioId} onChange={(e) => choosePortfolio(Number(e.target.value))}>
                {entries.map((entry) => (
                  <option key={entry.portfolio.id} value={entry.portfolio.id} disabled={childrenOf.has(entry.portfolio.id)}>
                    {indentedName(entry)}
                  </option>
                ))}
              </select>
            </div>

            <div className="field">
              <label htmlFor="tx-type">Transaction Type</label>
              <select id="tx-type" value={type} onChange={(e) => { setType(e.target.value as TransactionType); setError(null); }}>
                {TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
              </select>
            </div>

            <div className="field">
              <label htmlFor="tx-date">Date</label>
              <input id="tx-date" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
            </div>

            <div className="field">
              <label htmlFor="tx-settlement">Settlement Date (optional)</label>
              <input id="tx-settlement" type="date" value={settlementDate} min={date}
                     onChange={(e) => setSettlementDate(e.target.value)} />
            </div>

            {trade && (
              <>
                <div className="field">
                  <label htmlFor="tx-security">Security</label>
                  <select id="tx-security" value={securityId} onChange={(e) => setSecurityId(e.target.value)}>
                    <option value="">Choose a security…</option>
                    {securities.filter((s) => s.active).map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.name}{s.identifiers.symbol ? ` (${s.identifiers.symbol})` : ''}
                      </option>
                    ))}
                  </select>
                  {securities.length === 0 && (
                    <p className="muted">Your watchlist is empty. <Link to="/securities">Add a security</Link> first.</p>
                  )}
                </div>

                <div className="field">
                  <label htmlFor="tx-quantity">Quantity</label>
                  <input id="tx-quantity" value={quantity} inputMode="decimal" maxLength={21} placeholder="0"
                         onChange={(e) => setQuantity(e.target.value)} />
                </div>

                <div className="field">
                  <label htmlFor="tx-price">Price</label>
                  <input id="tx-price" value={price} inputMode="decimal" maxLength={21} placeholder="0.00"
                         onChange={(e) => setPrice(e.target.value)} />
                  {security?.priceDivisor === 100 && (
                    <p className="muted">
                      Quoted in minor units (e.g. pence): enter the price in {security.currency} (e.g. pounds).
                    </p>
                  )}
                </div>
              </>
            )}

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

            <div className="field">
              <label htmlFor="tx-amount">Amount</label>
              <input id="tx-amount" value={amount} readOnly={trade} inputMode="decimal" maxLength={21}
                     placeholder={trade ? 'Quantity × price' : '0.00'}
                     onChange={(e) => setAmountText(e.target.value)} />
            </div>

            <div className="field">
              <label htmlFor="tx-reference">Reference (optional)</label>
              <input id="tx-reference" value={reference} maxLength={100} onChange={(e) => setReference(e.target.value)} />
            </div>
          </div>

          <FormError message={error} />
          {notice && <p className="notice" role="status">{notice}</p>}
          <button className="btn form-submit" type="submit" disabled={busy}>
            {busy ? 'Please wait…' : 'Record transaction'}
          </button>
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
          <FormError message={listError} />
          {!listError && list === null && <p className="muted">Loading…</p>}
          {list && list.transactions.length === 0 && <p className="muted">No Transactions</p>}
          {list && list.transactions.length > 0 && (
            <>
              <div className="table-scroll">
                <table className="holdings">
                  <thead>
                    <tr>
                      <th>Type</th>
                      <th>Date</th>
                      <th>Settlement Date</th>
                      <th>Security</th>
                      <th className="num">Quantity</th>
                      <th className="num">Price</th>
                      <th>Currency</th>
                      <th className="num">Amount</th>
                      <th>Reference</th>
                      <th className="num">Balance</th>
                    </tr>
                  </thead>
                  <tbody>
                    {list.transactions.map((t) => (
                      <tr key={t.id}>
                        <td>{typeLabel(t.type)}</td>
                        <td className="nowrap">{t.date}</td>
                        <td className="nowrap">{t.settlementDate ?? ''}</td>
                        <td>{t.securityName ?? ''}</td>
                        <td className="num">
                          {t.quantity === null ? '' : Math.abs(t.quantity).toLocaleString(undefined, { maximumFractionDigits: 6 })}
                        </td>
                        <td className="num">
                          {t.price === null ? '' : t.price.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 6 })}
                        </td>
                        <td>{t.currency}</td>
                        <td className="num nowrap">{fixed(t.amount, listDigits, true)}</td>
                        <td>{t.reference ?? ''}</td>
                        <td className="num nowrap">{fixed(t.runningBalance, listDigits)}</td>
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
    </main>
  );
}
