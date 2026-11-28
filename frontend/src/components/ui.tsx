import { useState, type InputHTMLAttributes, type ReactNode } from 'react';
import { Link } from 'react-router-dom';

export function Card({ title, subtitle, wide, as: Tag = 'main', children }: {
  title: string;
  subtitle?: string;
  wide?: boolean;
  /** element to render as; use 'section' when several cards share a page */
  as?: 'main' | 'section';
  children: ReactNode;
}) {
  return (
    <Tag className={wide ? 'card wide' : 'card'}>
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
