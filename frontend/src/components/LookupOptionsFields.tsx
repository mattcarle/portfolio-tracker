import { withKind, type Kind, type LookupOptions, type Source } from '../lookup';
import { Field } from './ui';

const KINDS: { value: Kind; label: string }[] = [
  { value: 'FUND', label: 'Fund' },
  { value: 'ETF', label: 'ETF' },
  { value: 'STOCK', label: 'Stock' },
];

/**
 * The options of a security lookup, in this order: Type (Fund, ETF or Stock), Source (FT or Yahoo) and Currency
 * (optional). Choosing a type sets the source to suit it (FT for a fund or ETF, Yahoo for a stock); it can then be changed.
 * onSourceChange is called when the source ends up different, as the results then no longer apply.
 */
export default function LookupOptionsFields({ idPrefix, value, onChange, onSourceChange }: {
  idPrefix: string;
  value: LookupOptions;
  onChange: (options: LookupOptions) => void;
  onSourceChange: () => void;
}) {
  function change(next: LookupOptions) {
    onChange(next);
    if (next.source !== value.source) onSourceChange();
  }

  return (
    <>
      <fieldset className="source-radios">
        <legend>Type</legend>
        {KINDS.map((k) => (
          <label key={k.value} className="check">
            <input type="radio" name={`${idPrefix}-kind`} value={k.value} checked={value.kind === k.value}
                   onChange={() => change(withKind(value, k.value))} />
            {k.label}
          </label>
        ))}
      </fieldset>
      <fieldset className="source-radios">
        <legend>Source</legend>
        {(['FT', 'YAHOO'] as Source[]).map((s) => (
          <label key={s} className="check">
            <input type="radio" name={`${idPrefix}-source`} value={s} checked={value.source === s}
                   onChange={() => change({ ...value, source: s })} />
            {s === 'FT' ? 'FT' : 'Yahoo'}
          </label>
        ))}
      </fieldset>
      <Field label="Currency (optional)" id={`${idPrefix}-currency`} value={value.currency} maxLength={3}
             placeholder="e.g. GBP"
             onChange={(v) => onChange({ ...value, currency: v.toUpperCase().replace(/[^A-Z]/g, '') })} />
    </>
  );
}
