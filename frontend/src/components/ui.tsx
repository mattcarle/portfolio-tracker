import { useEffect, useRef, useState, type InputHTMLAttributes, type ReactNode } from 'react';
import { Link } from 'react-router-dom';

export function Card({ title, subtitle, wide, wider, as: Tag = 'main', children }: {
  title: string;
  subtitle?: string;
  wide?: boolean;
  /** wider still, for a card holding a table with many columns */
  wider?: boolean;
  /** element to render as; use 'section' when several cards share a page */
  as?: 'main' | 'section';
  children: ReactNode;
}) {
  return (
    <Tag className={wider ? 'card wider' : wide ? 'card wide' : 'card'}>
      <h1>{title}</h1>
      {subtitle && <p className="sub">{subtitle}</p>}
      {children}
    </Tag>
  );
}

interface FieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'onChange'> {
  label: string;
  id: string;
  value: string;
  onChange: (value: string) => void;
  error?: string;
}

function EyeIcon({ off }: { off: boolean }) {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
         strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
      <circle cx="12" cy="12" r="3" />
      {off && <line x1="3" y1="3" x2="21" y2="21" />}
    </svg>
  );
}

export function Field({ label, id, value, onChange, error, type, ...rest }: FieldProps) {
  const [visible, setVisible] = useState(false);
  const isPassword = type === 'password';

  const input = (
    <input
      id={id}
      type={isPassword && visible ? 'text' : type}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      aria-invalid={error ? true : undefined}
      aria-describedby={error ? `${id}-error` : undefined}
      {...rest}
    />
  );

  return (
    <>
      <label htmlFor={id}>{label}</label>
      {isPassword ? (
        <div className="input-wrap">
          {input}
          <button type="button" className="eye" onClick={() => setVisible((v) => !v)}
                  aria-label={visible ? 'Hide password' : 'Show password'} aria-pressed={visible}
                  title={visible ? 'Hide password' : 'Show password'}>
            <EyeIcon off={visible} />
          </button>
        </div>
      ) : (
        input
      )}
      {error && (
        <p className="error" id={`${id}-error`}>
          {error}
        </p>
      )}
    </>
  );
}

export function FormError({ message }: { message?: string | null }) {
  return message ? (
    <p className="error" role="alert">
      {message}
    </p>
  ) : null;
}

export function SubmitButton({ busy, children }: { busy: boolean; children: ReactNode }) {
  return (
    <button className="btn" type="submit" disabled={busy}>
      {busy ? 'Please wait…' : children}
    </button>
  );
}

export function MessageCard({ title, text }: { title: string; text: string }) {
  return (
    <Card title={title}>
      <p>{text}</p>
      <Link className="btn" to="/login">
        Go to login
      </Link>
    </Card>
  );
}

/**
 * A modal confirmation box. Escape, the Cancel button or a click outside it calls onCancel; the focus starts on
 * Cancel so that Enter does not confirm by accident.
 */
export function ConfirmDialog({ open, title, confirmLabel = 'Confirm', danger, onConfirm, onCancel, children }: {
  open: boolean;
  title: string;
  confirmLabel?: string;
  danger?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);

  return (
    <dialog
      ref={ref}
      className="confirm-dialog"
      aria-labelledby="confirm-dialog-title"
      onCancel={(e) => { e.preventDefault(); onCancel(); }}
      onClick={(e) => { if (e.target === e.currentTarget) onCancel(); }}
    >
      <div className="confirm-body">
        <h2 id="confirm-dialog-title">{title}</h2>
        {children}
        <div className="confirm-actions">
          <button type="button" className="btn secondary" autoFocus onClick={onCancel}>Cancel</button>
          <button type="button" className={danger ? 'btn danger' : 'btn'} onClick={onConfirm}>{confirmLabel}</button>
        </div>
      </div>
    </dialog>
  );
}

/** A modal message with a single OK button. Escape, OK or a click outside it calls onClose. */
export function MessageDialog({ open, title, onClose, children }: {
  open: boolean;
  title: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);

  return (
    <dialog
      ref={ref}
      className="confirm-dialog"
      aria-labelledby="message-dialog-title"
      onCancel={(e) => { e.preventDefault(); onClose(); }}
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="confirm-body">
        <h2 id="message-dialog-title">{title}</h2>
        {children}
        <div className="confirm-actions">
          <button type="button" className="btn" autoFocus onClick={onClose}>OK</button>
        </div>
      </div>
    </dialog>
  );
}
