import { useRef } from 'react';

/** A date as shown in the date pickers: the day of the week and a two-digit year, e.g. "Fri 04/12/26". */
export function pickerDate(iso: string): string {
  if (!iso) return 'Select date';
  const [y, m, d] = iso.split('-').map(Number);
  const weekday = new Date(y, m - 1, d).toLocaleDateString('en-GB', { weekday: 'short' });
  const two = (n: number) => String(n).padStart(2, '0');
  return `${weekday} ${two(d)}/${two(m)}/${two(y % 100)}`;
}

/**
 * A date picker that shows the date in its own short format (a native date input cannot be formatted). The browser's
 * date input does the picking, hidden behind the button; it is also what keeps the date within `min` and `max`.
 * `id` is the id of the button, so a label can point at it.
 */
export default function DatePicker({ id, value, min, max, onChange, invalid, describedBy }: {
  id: string; value: string; min?: string; max?: string; onChange: (value: string) => void;
  invalid?: boolean; describedBy?: string;
}) {
  const input = useRef<HTMLInputElement>(null);
  return (
    <div className="date-picker">
      <button type="button" id={id} className="date-display" aria-invalid={invalid ? true : undefined}
              aria-describedby={describedBy} onClick={() => input.current?.showPicker()}>
        <span>{pickerDate(value)}</span>
        <svg className="date-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
             strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <rect x="3" y="5" width="18" height="16" rx="2" /><path d="M3 10h18M8 3v4M16 3v4" />
        </svg>
      </button>
      <input ref={input} type="date" className="date-native" tabIndex={-1} aria-hidden="true" value={value} min={min} max={max}
             onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}
