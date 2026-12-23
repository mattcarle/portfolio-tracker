import { useEffect, useMemo, useState } from 'react';
import {
  Area, AreaChart, Bar, BarChart, CartesianGrid, Cell, ComposedChart, LabelList, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import { api, type HoldingHistory } from '../api';
import { localeDate } from '../dates';
import { FormError } from './ui';

type ChartType = 'value-vs-book' | 'net-gain' | 'by-holding' | 'performance' | 'allocation';

const CHART_TYPES: [ChartType, string][] = [
  ['value-vs-book', 'Value vs. Cost'],
  ['net-gain', 'Profit & Loss'],
  ['by-holding', 'Value by Holding'],
  ['performance', 'Performance by Holding'],
  ['allocation', 'Allocation by Holding'],
];

const PALETTE = ['#1f6feb', '#e8710a', '#2da44e', '#8250df', '#d1242f', '#0891b2', '#bf8700', '#c2410c', '#5b6b7b', '#db2777',
  '#4d7c0f', '#0f766e'];
const BOOK = 'bookValue';
const GAIN = '#067647';
const LOSS = '#b42318';

/** Graphs of a portfolio's value over the period from..to (yyyy-mm-dd), in the reference currency. */
export default function HoldingsGraph({ portfolioId, from, to, includeCash, include, version }: {
  portfolioId: number; from: string; to: string; includeCash: boolean;
  /** the holdings to count, as "portfolioId:securityId"; undefined for all of them */
  include?: string[];
  /** changed to fetch the history again */
  version: number;
}) {
  const [chartType, setChartType] = useState<ChartType>('value-vs-book');
  // the selection as a string, so that an equal one does not fetch again
  const includeKey = include ? [...include].sort().join(",") : "";
  const [history, setHistory] = useState<HoldingHistory | null>(null);
  const [error, setError] = useState<string | null>(null);
  /** the column of the holding whose line the pointer is on (chart 3) */
  const [hovered, setHovered] = useState<string | null>(null);

  useEffect(() => {
    let stale = false;
    setHistory(null);
    setError(null);
    api.getHoldingHistory(portfolioId, from, to, includeCash, include)
      .then((h) => { if (!stale) setHistory(h); })
      .catch((err) => { if (!stale) setError(err instanceof Error ? err.message : 'Could not load the graph.'); });
    return () => { stale = true; };
  }, [portfolioId, from, to, includeCash, includeKey, version]);

  const currency = history?.referenceCurrency ?? 'GBP';
  // axis ticks and labels: £400k, £1.2m (the tooltips show the exact amounts)
  const money = useMemo(() => {
    const f = new Intl.NumberFormat('en-GB', { style: 'currency', currency, maximumFractionDigits: 0 });
    const symbol = f.formatToParts(0).find((p) => p.type === 'currency')?.value ?? '';
    const scaled = (n: number, unit: number, suffix: string) => `${Number((n / unit).toFixed(n / unit < 10 ? 2 : n / unit < 100 ? 1 : 0))}${suffix}`;
    return (v: number) => {
      const a = Math.abs(v);
      const text = a >= 1e9 ? scaled(a, 1e9, 'bn') : a >= 1e6 ? scaled(a, 1e6, 'm') : a >= 1e4 ? scaled(a, 1e3, 'k') : f.format(a).replace(symbol, '');
      return `${v < 0 ? '-' : ''}${symbol}${text}`;
    };
  }, [currency]);
  const exactMoney = useMemo(() => {
    const f = new Intl.NumberFormat('en-GB', { style: 'currency', currency });
    return (v: number) => f.format(v);
  }, [currency]);
  const shortDate = (d: string) => new Date(`${d}T00:00:00`).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });

  // one row for each date; each security's value in a column of its own (0 where it was not held, so that they stack)
  const holdings = useMemo(() => {
    const names = new Map<string, string>();   // column key -> name
    const totals = new Map<string, number>();
    for (const p of history?.points ?? []) {
      for (const i of p.items) {
        const key = i.securityId === null ? 'cash' : `s${i.securityId}`;
        names.set(key, i.name);
        totals.set(key, Math.max(totals.get(key) ?? 0, i.marketValue));
      }
    }
    const keys = [...names.keys()].sort((a, b) => (totals.get(b) ?? 0) - (totals.get(a) ?? 0));
    const rows = (history?.points ?? []).map((p) => {
      const row: Record<string, number | string | null> = { date: p.date, bookValue: p.bookValue };
      for (const k of keys) row[k] = 0;
      for (const i of p.items) row[i.securityId === null ? 'cash' : `s${i.securityId}`] = i.marketValue;
      return row;
    });
    return { keys, names, rows };
  }, [history]);

  // each security's price as a percentage change from its first price in the period (the versus date, unless it was
  // bought later); null where it was not held
  const performance = useMemo(() => {
    const base = new Map<string, number>();
    const names = new Map<string, string>();
    const rows = (history?.points ?? []).map((p) => {
      const row: Record<string, number | string | null> = { date: p.date };
      for (const i of p.items) {
        if (i.securityId === null || i.price === null) continue;
        const key = `s${i.securityId}`;
        if (!base.has(key) && i.price > 0) {
          base.set(key, i.price);
          names.set(key, i.name);
        }
        const start = base.get(key);
        if (start !== undefined) row[key] = (i.price / start - 1) * 100;
      }
      return row;
    });
    const keys = [...names.keys()].sort((a, b) => names.get(a)!.localeCompare(names.get(b)!));
    return { keys, names, rows };
  }, [history]);
  const percent = (v: number, digits = 2) => `${v > 0 ? '+' : ''}${v.toFixed(digits)}%`;

  const gainRange = useMemo(() => {
    const gains = (history?.points ?? []).map((p) => p.gain);
    return { min: Math.min(0, ...gains), max: Math.max(0, ...gains) };
  }, [history]);

  const last = history?.points[history.points.length - 1];
  // largest market value first (the top bar)
  const slices = (last?.items ?? []).filter((i) => i.marketValue > 0).sort((a, b) => b.marketValue - a.marketValue);
  const sliceTotal = slices.reduce((n, i) => n + i.marketValue, 0);

  /** fitToData: the value axis fits the data instead of starting from zero (the two lines are often close together) */
  const makeAxes = (fitToData = false) => (
    <>
      <CartesianGrid strokeDasharray="3 3" className="graph-grid" />
      <XAxis dataKey="date" tickFormatter={shortDate} minTickGap={24} />
      <YAxis tickFormatter={money} width={80} domain={fitToData ? ["auto", "auto"] : undefined} />
    </>
  );
  const axes = makeAxes();
  const labelDate = (d: unknown) => localeDate(String(d));

  let chart = null;
  if (history !== null && history.points.length > 0) {
    if (chartType === 'value-vs-book') {
      chart = (
        <LineChart data={history.points} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          {makeAxes(true)}
          <Tooltip formatter={(v) => exactMoney(Number(v))} labelFormatter={labelDate} />
          <Legend />
          <Line type="monotone" dataKey="marketValue" name="Market Value" stroke="#1f6feb" strokeWidth={2} dot={false} />
          <Line type="monotone" dataKey="bookValue" name="Book Value" stroke="#e8710a" strokeWidth={2} dot={false} />
        </LineChart>
      );
    } else if (chartType === 'net-gain') {
      // the line is green above zero and red below it: a gradient that changes colour at the zero line
      const { min, max } = gainRange;
      const zero = max === min ? 1 : max / (max - min);
      chart = (
        <AreaChart data={history.points} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          <defs>
            <linearGradient id="gain-stroke" x1="0" y1="0" x2="0" y2="1">
              <stop offset={zero} stopColor={GAIN} />
              <stop offset={zero} stopColor={LOSS} />
            </linearGradient>
            <linearGradient id="gain-fill" x1="0" y1="0" x2="0" y2="1">
              <stop offset={zero} stopColor={GAIN} stopOpacity={0.25} />
              <stop offset={zero} stopColor={LOSS} stopOpacity={0.25} />
            </linearGradient>
          </defs>
          {axes}
          {/* the series colour is a gradient, which cannot colour text: the amount is green or red by its sign */}
          <Tooltip content={({ active, payload, label }) => {
            if (!active || !payload?.length) return null;
            const v = Number(payload[0].value);
            return (
              <div className="graph-tooltip">
                <div>{labelDate(label)}</div>
                <div>Profit &amp; Loss: <strong style={{ color: v > 0 ? GAIN : v < 0 ? LOSS : undefined }}>{exactMoney(v)}</strong></div>
              </div>
            );
          }} />
          <Area type="monotone" dataKey="gain" name="Net Gain/Loss" stroke="url(#gain-stroke)" strokeWidth={2}
                fill="url(#gain-fill)" baseValue={0} dot={false} />
        </AreaChart>
      );
    } else if (chartType === 'by-holding') {
      // stacked, the largest holding at the bottom; no legend: a holding's name shows only while the pointer is over
      // its band, which is also highlighted
      chart = (
        <ComposedChart data={holdings.rows} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          {axes}
          <Tooltip content={({ active, payload, label }) => {
            const hit = hovered === null ? undefined : payload?.find((p) => p.dataKey === hovered);
            if (!active || !hit) return null;
            return (
              <div className="graph-tooltip">
                <strong>{hovered === BOOK ? "Book Value" : holdings.names.get(hovered!)}</strong>
                <div>{labelDate(label)}</div>
                <div>{exactMoney(Number((hit.payload as Record<string, number>)[hovered!] ?? 0))}</div>
              </div>
            );
          }} />
          {holdings.keys.map((k, i) => (
            <Area key={k} type="monotone" dataKey={k} name={holdings.names.get(k)} stackId="holdings"
                  stroke={PALETTE[i % PALETTE.length]} fill={PALETTE[i % PALETTE.length]} strokeWidth={hovered === k ? 2.5 : 1.5}
                  fillOpacity={hovered === null ? 0.55 : hovered === k ? 0.9 : 0.2} dot={false} activeDot={false}
                  isAnimationActive={false}
                  onMouseEnter={() => setHovered(k)} onMouseLeave={() => setHovered(null)} />
          ))}
          {/* the total book value: a dashed line over the stack, with a wide transparent line to point at */}
          <Line type="monotone" dataKey={BOOK} name="Book Value" stroke="currentColor" strokeWidth={hovered === BOOK ? 3 : 2}
                strokeDasharray="6 4" dot={false} activeDot={false} isAnimationActive={false} />
          <Line type="monotone" dataKey={BOOK} stroke="transparent" strokeWidth={16} dot={false} activeDot={false}
                legendType="none" isAnimationActive={false}
                onMouseEnter={() => setHovered(BOOK)} onMouseLeave={() => setHovered(null)} />
        </ComposedChart>
      );
    } else if (chartType === 'performance') {
      // no legend, as for the values by holding: a line's name shows while the pointer is over it
      chart = (
        <LineChart data={performance.rows} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" className="graph-grid" />
          <XAxis dataKey="date" tickFormatter={shortDate} minTickGap={24} />
          <YAxis tickFormatter={(v) => percent(Number(v), 0)} width={60} domain={['auto', 'auto']} />
          <ReferenceLine y={0} stroke="currentColor" strokeOpacity={0.5} />
          <Tooltip content={({ active, payload, label }) => {
            const hit = hovered === null ? undefined : payload?.find((p) => p.dataKey === hovered);
            if (!active || !hit) return null;
            return (
              <div className="graph-tooltip">
                <strong>{performance.names.get(hovered!)}</strong>
                <div>{labelDate(label)}</div>
                <div>{percent(Number(hit.value))}</div>
              </div>
            );
          }} />
          {performance.keys.map((k, i) => (
            <Line key={k} type="monotone" dataKey={k} name={performance.names.get(k)} stroke={PALETTE[i % PALETTE.length]}
                  strokeWidth={hovered === k ? 3.5 : 1.75} strokeOpacity={hovered === null || hovered === k ? 1 : 0.25}
                  dot={false} activeDot={false} isAnimationActive={false} />
          ))}
          {/* wide transparent lines to point at */}
          {performance.keys.map((k) => (
            <Line key={`hit-${k}`} type="monotone" dataKey={k} stroke="transparent" strokeWidth={12} dot={false}
                  activeDot={false} legendType="none" isAnimationActive={false}
                  onMouseEnter={() => setHovered(k)} onMouseLeave={() => setHovered(null)} />
          ))}
        </LineChart>
      );
    } else {
      const pct = (v: number) => `${((v / sliceTotal) * 100).toFixed(1)}%`;
      chart = (
        <BarChart data={slices} layout="vertical" margin={{ top: 8, right: 150, bottom: 0, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" className="graph-grid" horizontal={false} />
          <XAxis type="number" tickFormatter={money} />
          <YAxis type="category" dataKey="name" hide />
          <Tooltip cursor={{ fill: 'rgba(128,128,128,.12)' }} content={({ active, payload }) => (
            active && payload?.length ? <div className="graph-tooltip">{String(payload[0].payload.name)}</div> : null
          )} />
          <Bar dataKey="marketValue" name="Market Value">
            {slices.map((s, i) => <Cell key={s.securityId ?? 'cash'} fill={PALETTE[i % PALETTE.length]} />)}
            <LabelList dataKey="marketValue" position="right" className="graph-bar-label"
                       formatter={(v) => `${pct(Number(v))} · ${money(Number(v))}`} />
          </Bar>
        </BarChart>
      );
    }
  }

  return (
    <section className="holdings-graph" aria-label="Graph">
      <div className="graph-controls">
        <label htmlFor="chart-type">Chart Type</label>
        <select id="chart-type" value={chartType} onChange={(e) => setChartType(e.target.value as ChartType)}>
          {CHART_TYPES.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select>
        {chartType === 'allocation' && last && <span className="muted">As of {localeDate(last.date)}</span>}
      </div>
      <FormError message={error} />
      {!error && history === null && <p className="muted">Loading…</p>}
      {history !== null && history.points.length > 0 && chartType === 'allocation' && slices.length === 0 && (
        <p className="muted">No holdings with a value on {localeDate(last!.date)}.</p>
      )}
      {chart && !(chartType === 'allocation' && slices.length === 0) && (
        <div className="graph-area" style={chartType === 'allocation' ? { height: Math.max(240, slices.length * 38 + 60) } : undefined}>
          <ResponsiveContainer width="100%" height="100%">{chart}</ResponsiveContainer>
        </div>
      )}
      {history !== null && history.missingRates.length > 0 && (
        <p className="muted">No exchange rate to {history.referenceCurrency} for {history.missingRates.join(', ')} on some dates, so left out.</p>
      )}
    </section>
  );
}
