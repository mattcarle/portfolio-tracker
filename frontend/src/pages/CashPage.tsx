import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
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

/** Deposits and withdrawals for one portfolio, opened from its Manage Portfolio page (/portfolios/:id/cash). */
export default function CashPage() {
  const { id } = useParams();
  const portfolioId = Number(id);

  const [portfolio, setPortfolio] = useState<Portfolio | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [summary, setSummary] = useState<CashSummary | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [kind, setKind] = useState<Kind>('DEPOSIT');
  const [date, setDate] = useState(today);
  const [currency, setCurrency] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadSummary = useCallback(() => api.getCash(portfolioId).then(setSummary), [portfolioId]);

  useEffect(() => {
    if (!Number.isInteger(portfolioId)) {
      setLoadError('Portfolio not found.');
      return;
    }
    setLoadError(null);
    Promise.all([api.getPortfolio(portfolioId), api.listCurrencies(), loadSummary()])
      .then(([p, c]) => {
        setPortfolio(p);
        setCurrencies(c);
      })
      .catch((e) => setLoadError(e instanceof Error ? e.message : 'Could not load the cash details.'));
  }, [portfolioId, loadSummary]);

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
    if (!code || decimals === null) return setError('Choose a currency.');
    if (!amountPattern(decimals).test(text) || Number(text) === 0) {
      return setError(`Enter an amount greater than zero (${currency}: ${decimalsText(decimals)}).`);
    }
    if (!date) return setError('Choose a date.');

    setBusy(true);
    setError(null);
    try {
      await api.createCashTransaction({
        portfolioId,
        date,
        amount: kind === 'DEPOSIT' ? Number(text) : -Number(text),
        currency: code,
        description: description.trim() || null,
      });
      setAmount('');
      setDescription('');
      await loadSummary();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not record the transaction.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card title="Cash" subtitle={portfolio?.name} wide>
      <FormError message={loadError} />
      {!loadError && !portfolio && <p className="muted">Loading…</p>}

      {portfolio && summary && (
        <>
          <section>
            <h2>Cash balances</h2>
            {summary.balances.length === 0 ? (
              <p className="muted">No cash recorded for this portfolio yet.</p>
            ) : (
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
            )}
          </section>

          <form onSubmit={onSubmit} className="panel">
            <h2>Record a deposit or withdrawal</h2>
            <label htmlFor="cash-portfolio">Portfolio</label>
            <input id="cash-portfolio" value={portfolio.name} readOnly />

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

            <Field label="Description (optional)" id="cash-description" value={description}
                   onChange={setDescription} maxLength={500} />

            <FormError message={error} />
            <SubmitButton busy={busy}>{kind === 'DEPOSIT' ? 'Record deposit' : 'Record withdrawal'}</SubmitButton>
          </form>

          <section>
            <h2>Deposits and withdrawals</h2>
            {summary.transactions.length === 0 ? (
              <p className="muted">None yet.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>Date</th><th>Type</th><th>Description</th>
                    <th className="num">Amount</th><th className="num">Balance after</th>
                  </tr>
                </thead>
                <tbody>
                  {summary.transactions.map((t) => (
                    <tr key={t.transactionId}>
                      <td>{t.date}</td>
                      <td>{t.type === 'DEPOSIT' ? 'Deposit' : 'Withdrawal'}</td>
                      <td>{t.description ?? '—'}</td>
                      <td className="num">{money(t.amount, t.currency)}</td>
                      <td className="num">{money(t.cashBalance, t.currency)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}

      <Link className="btn secondary" to={Number.isInteger(portfolioId) ? `/portfolios/${portfolioId}` : '/portfolios'}>
        Back to portfolio
      </Link>
    </Card>
  );
}
