import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, type CashSummary, type Currency, type Portfolio } from '../api';
import { Card, Field, FormError, SubmitButton } from '../components/ui';

type Kind = 'DEPOSIT' | 'WITHDRAWAL';

/** Regex for an amount with at most `decimals` decimal places (the currency's minor units). */
function amountPattern(decimals: number): RegExp {
  return decimals === 0 ? /^\d{1,15}$/ : new RegExp(String.raw`^\d{1,15}(\.\d{1,${decimals}})?$`);
}

function decimalsText(decimals: number): string {
  return decimals === 0 ? 'whole numbers only' : `up to ${decimals} decimal place${decimals === 1 ? '' : 's'}`;
}

/** Today's date in the browser's time zone, as yyyy-mm-dd. */
function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

function money(n: number, currency: string | null): string {
  const text = n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 4 });
  return currency ? `${text} ${currency}` : text;
}

export default function CashPage() {
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [portfolioId, setPortfolioId] = useState('');
  const [kind, setKind] = useState<Kind>('DEPOSIT');
  const [date, setDate] = useState(today);
  const [amount, setAmount] = useState('');
  const [currency, setCurrency] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [summary, setSummary] = useState<CashSummary | null>(null);
  const [summaryError, setSummaryError] = useState<string | null>(null);
  const [reload, setReload] = useState(0); // bumped to re-fetch after recording a movement

  const [currencies, setCurrencies] = useState<Currency[]>([]);

  useEffect(() => {
    api.listPortfolios().then(setPortfolios).catch((e) =>
      setLoadError(e instanceof Error ? e.message : 'Could not load portfolios.'));
    api.listCurrencies().then(setCurrencies).catch((e) =>
      setLoadError(e instanceof Error ? e.message : 'Could not load currencies.'));
  }, []);

  // Load the chosen portfolio's balance and history (and again after each recorded movement).
  useEffect(() => {
    setSummaryError(null);
    if (!portfolioId) {
      setSummary(null);
      return;
    }
    let stale = false;
    api.getCash(Number(portfolioId))
      .then((s) => { if (!stale) setSummary(s); })
      .catch((e) => {
        if (stale) return;
        setSummary(null);
        setSummaryError(e instanceof Error ? e.message : 'Could not load the cash balance.');
      });
    return () => { stale = true; };
  }, [portfolioId, reload]);

  // Cash is held in portfolios that have no sub-portfolios (the same ones that can be managed).
  const leaves = (portfolios ?? []).filter((p) => !portfolios!.some((q) => q.parentId === p.id));

  // The amount's precision follows the currency's minor units (2 for USD, 0 for JPY, ...).
  const decimals = currencies.find((c) => c.code === currency)?.minorUnits ?? null;
  const amountText = amount.trim();
  const amountError =
    amountText && decimals !== null && !amountPattern(decimals).test(amountText)
      ? `${currency} amounts allow ${decimalsText(decimals)}.`
      : undefined;

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const code = currency;
    const text = amountText;
    if (!portfolioId) return setError('Choose a portfolio.');
    if (!code || decimals === null) return setError('Choose a currency.');
    if (!amountPattern(decimals).test(text) || Number(text) === 0) {
      return setError(`Enter an amount greater than zero (${currency}: ${decimalsText(decimals)}).`);
    }
    if (!date) return setError('Choose a date.');

    setBusy(true);
    setError(null);
    try {
      await api.createCashTransaction({
        portfolioId: Number(portfolioId),
        date,
        amount: kind === 'DEPOSIT' ? Number(text) : -Number(text),
        currency: code,
      });
      setAmount('');
      setReload((n) => n + 1);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not record the transaction.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card title="Cash" subtitle="Record a deposit into, or a withdrawal from, a portfolio's cash balance." wide>
      <FormError message={loadError} />
      {portfolios && leaves.length === 0 && (
        <p className="muted">You have no portfolios yet. <Link to="/portfolios">Create one</Link> first.</p>
      )}

      {leaves.length > 0 && (
        <form onSubmit={onSubmit}>
          <label htmlFor="cash-portfolio">Portfolio</label>
          <select id="cash-portfolio" value={portfolioId} onChange={(e) => setPortfolioId(e.target.value)}>
            <option value="">Choose a portfolio…</option>
            {leaves.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
          </select>

          <label htmlFor="cash-kind">Type</label>
          <select id="cash-kind" value={kind} onChange={(e) => setKind(e.target.value as Kind)}>
            <option value="DEPOSIT">Deposit</option>
            <option value="WITHDRAWAL">Withdrawal</option>
          </select>

          <label htmlFor="cash-date">Date</label>
          <input id="cash-date" type="date" value={date} onChange={(e) => setDate(e.target.value)} />

          <label htmlFor="cash-currency">Currency</label>
          <select id="cash-currency" value={currency} onChange={(e) => setCurrency(e.target.value)}>
            <option value="">Choose a currency…</option>
            {currencies.map((c) => <option key={c.code} value={c.code}>{c.code} — {c.name}</option>)}
          </select>

          <Field label="Amount" id="cash-amount" value={amount} onChange={setAmount}
                 inputMode={decimals === 0 ? 'numeric' : 'decimal'} maxLength={21} error={amountError}
                 placeholder={decimals === null ? '' : decimals === 0 ? '0' : `0.${'0'.repeat(decimals)}`} />
          {decimals !== null && !amountError && (
            <p className="muted">{currency} amounts allow {decimalsText(decimals)}.</p>
          )}

          <FormError message={error} />
          <SubmitButton busy={busy}>{kind === 'DEPOSIT' ? 'Record deposit' : 'Record withdrawal'}</SubmitButton>
        </form>
      )}

      {portfolioId && (
        <section>
          <FormError message={summaryError} />
          {summary && (
            <>
              <h2>Balances</h2>
              {summary.balances.length > 0 ? (
                <table>
                  <thead>
                    <tr><th>Currency</th><th className="num">Balance</th><th>As of</th></tr>
                  </thead>
                  <tbody>
                    {summary.balances.map((b) => (
                      <tr key={b.currency}>
                        <td>{b.currency}</td>
                        <td className="num"><strong>{money(b.amount, null)}</strong></td>
                        <td>{b.asOfDate}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              ) : (
                <p className="muted">No cash recorded for this portfolio yet.</p>
              )}

              <h2>Deposits and withdrawals</h2>
              {summary.transactions.length === 0 ? (
                <p className="muted">None yet.</p>
              ) : (
                <table>
                  <thead>
                    <tr><th>Date</th><th>Type</th><th className="num">Amount</th><th className="num">Balance after</th></tr>
                  </thead>
                  <tbody>
                    {summary.transactions.map((t) => (
                      <tr key={t.transactionId}>
                        <td>{t.date}</td>
                        <td>{t.type === 'DEPOSIT' ? 'Deposit' : 'Withdrawal'}</td>
                        <td className="num">{money(t.amount, t.currency)}</td>
                        <td className="num">{money(t.cashBalance, t.currency)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </>
          )}
        </section>
      )}

      <Link className="btn secondary" to="/home">Back</Link>
    </Card>
  );
}
