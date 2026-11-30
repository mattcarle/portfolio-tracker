import { useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api, type Currency, type Portfolio, type Security, type TradeResult } from '../api';
import { Card, Field, FormError } from '../components/ui';

type Side = 'BUY' | 'SELL';

const NUMBER_RE = /^\d{1,14}(\.\d{1,6})?$/; // matches the API: up to 14 integer and 6 decimal digits

/** Today's date in the browser's time zone, as yyyy-mm-dd. */
function today(): string {
  return new Date().toLocaleDateString('sv-SE');
}

function num(n: number, maxDecimals = 6): string {
  return n.toLocaleString(undefined, { maximumFractionDigits: maxDecimals });
}

/** Buy or sell for one portfolio, opened from its Manage Portfolio page (/portfolios/:id/trades). */
export default function TradesPage() {
  const { id } = useParams();
  const portfolioId = Number(id);
  const [portfolio, setPortfolio] = useState<Portfolio | null>(null);
  const [securities, setSecurities] = useState<Security[] | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [securityId, setSecurityId] = useState('');
  const [side, setSide] = useState<Side>('BUY');
  const [date, setDate] = useState(today);
  const [settlementDate, setSettlementDate] = useState('');
  const [quantity, setQuantity] = useState('');
  const [price, setPrice] = useState('');
  const [description, setDescription] = useState('');
  const [reference, setReference] = useState('');

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<{ side: Side; securityName: string; result: TradeResult } | null>(null);

  useEffect(() => {
    if (!Number.isInteger(portfolioId)) {
      setLoadError('Portfolio not found.');
      return;
    }
    api.getPortfolio(portfolioId).then(setPortfolio).catch((e) =>
      setLoadError(e instanceof Error ? e.message : 'Could not load the portfolio.'));
    api.listCurrencies().then(setCurrencies).catch((e) =>
      setLoadError(e instanceof Error ? e.message : 'Could not load currencies.'));
    api.listSecurities().then(setSecurities).catch((e) =>
      setLoadError(e instanceof Error ? e.message : 'Could not load securities.'));
  }, [portfolioId]);

  const security = securities?.find((s) => String(s.id) === securityId) ?? null;

  const qtyOk = NUMBER_RE.test(quantity.trim()) && Number(quantity) > 0;
  const priceOk = NUMBER_RE.test(price.trim());
  const value = qtyOk && priceOk ? Number(quantity) * Number(price) : null;

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!security) return setError('Choose a security.');
    if (!security.currency) return setError('This security has no currency, so it cannot be traded.');
    if (!date) return setError('Choose the trade date.');
    if (settlementDate && settlementDate < date) return setError('The settlement date cannot be before the trade date.');
    if (!qtyOk) return setError('Enter a quantity greater than zero (up to 6 decimal places).');
    if (!priceOk) return setError('Enter a price of zero or more (up to 6 decimal places).');

    setBusy(true);
    setError(null);
    setDone(null);
    try {
      const result = await api.createTrade({
        portfolioId,
        securityId: security.id,
        date,
        settlementDate: settlementDate || null,
        quantity: side === 'BUY' ? Number(quantity) : -Number(quantity),
        price: Number(price),
        description: description.trim() || null,
        reference: reference.trim() || null,
      });
      setDone({ side, securityName: security.name, result });
      setQuantity('');
      setDescription('');
      setReference('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not record the trade.');
    } finally {
      setBusy(false);
    }
  }

  // Cash amounts are shown to the currency's minor units (2 for GBP, 0 for JPY, ...), as the server rounds them.
  const money = (n: number, code: string) => {
    const d = currencies.find((c) => c.code === code)?.minorUnits ?? 2;
    return `${n.toLocaleString(undefined, { minimumFractionDigits: d, maximumFractionDigits: d })} ${code}`;
  };

  const ready = portfolio !== null && securities !== null;

  return (
    <Card title="Trade" subtitle={portfolio?.name} wide>
      <FormError message={loadError} />
      {!loadError && !ready && <p className="muted">Loading…</p>}
      {ready && securities.length === 0 && (
        <p className="muted">Your watchlist is empty. <Link to="/securities">Add a security</Link> first.</p>
      )}

      {ready && securities.length > 0 && (
        <form onSubmit={onSubmit}>
          <label htmlFor="trade-portfolio">Portfolio</label>
          <input id="trade-portfolio" value={portfolio.name} readOnly />

          <label htmlFor="trade-security">Security</label>
          <select id="trade-security" value={securityId} onChange={(e) => setSecurityId(e.target.value)}>
            <option value="">Choose a security…</option>
            {securities.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}{s.identifiers.symbol ? ` (${s.identifiers.symbol})` : ''}
              </option>
            ))}
          </select>
          {security && !security.currency && (
            <p className="error">This security has no currency, so it cannot be traded.</p>
          )}

          <label htmlFor="trade-side">Type</label>
          <select id="trade-side" value={side} onChange={(e) => setSide(e.target.value as Side)}>
            <option value="BUY">Buy</option>
            <option value="SELL">Sell</option>
          </select>

          <label htmlFor="trade-date">Trade date</label>
          <input id="trade-date" type="date" value={date} onChange={(e) => setDate(e.target.value)} />

          <label htmlFor="trade-settlement">Settlement date (optional)</label>
          <input id="trade-settlement" type="date" value={settlementDate} min={date}
                 onChange={(e) => setSettlementDate(e.target.value)} />

          <Field label="Quantity" id="trade-quantity" value={quantity} onChange={setQuantity}
                 inputMode="decimal" maxLength={21} placeholder="0" />
          <Field label={security?.currency ? `Price (${security.currency})` : 'Price'} id="trade-price"
                 value={price} onChange={setPrice} inputMode="decimal" maxLength={21} placeholder="0.00" />
          {security?.priceDivisor === 100 && (
            <p className="muted">
              This security is quoted in minor units (e.g. pence). Enter the price in {security.currency}
              (e.g. pounds), i.e. the quoted price divided by 100.
            </p>
          )}
          {value !== null && security?.currency && (
            <p className="muted">
              Trade value: {money(value, security.currency)}
              {side === 'BUY' ? ' (paid from cash)' : ' (added to cash)'}
            </p>
          )}

          <Field label="Description (optional)" id="trade-description" value={description}
                 onChange={setDescription} maxLength={500} />
          <Field label="Reference (optional)" id="trade-reference" value={reference}
                 onChange={setReference} maxLength={100} />

          <FormError message={error} />
          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Please wait…' : side === 'BUY' ? 'Record buy' : 'Record sell'}
          </button>
        </form>
      )}

      {done && (
        <section className="panel" role="status">
          <h2>Trade recorded</h2>
          <p>
            {done.side === 'BUY' ? 'Bought' : 'Sold'} <strong>{num(Math.abs(done.result.quantity))}</strong>{' '}
            {done.securityName} at {num(done.result.price)} {done.result.currency} on {done.result.date}.
          </p>
          <ul>
            <li>
              Cash: {money(done.result.cashAmount, done.result.currency)}; {done.result.currency} balance at the end of {done.result.date} is{' '}
              <strong>{money(done.result.cashBalance, done.result.currency)}</strong>
            </li>
            <li>Holding at the end of {done.result.date} is <strong>{num(done.result.holdingQuantity)}</strong></li>
          </ul>
        </section>
      )}

      <Link className="btn secondary" to={Number.isInteger(portfolioId) ? `/portfolios/${portfolioId}` : '/portfolios'}>
        Back to portfolio
      </Link>
    </Card>
  );
}
