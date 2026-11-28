import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Card, Field, FormError, MessageCard, SubmitButton } from '../components/ui';
import { validateConfirm, validatePassword } from '../validation';

type Stage = 'checking' | 'invalid' | 'form' | 'done';

export default function ResetPasswordPage() {
  const [params] = useSearchParams();
  const token = params.get('token') ?? '';
  const [stage, setStage] = useState<Stage>('checking');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [errors, setErrors] = useState<Record<string, string | undefined>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const checked = useRef(false);

  useEffect(() => {
    if (checked.current) return; // StrictMode runs effects twice in dev
    checked.current = true;
    if (!token) {
      setStage('invalid');
      return;
    }
    api.validateResetToken(token)
      .then((r) => setStage(r.valid ? 'form' : 'invalid'))
      .catch(() => setStage('invalid'));
  }, [token]);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const found = { password: validatePassword(password), confirm: validateConfirm(password, confirm) };
    setErrors(found);
    setFormError(null);
    if (found.password || found.confirm) return;

    setBusy(true);
    try {
      await api.resetPassword(token, password);
      setStage('done');
    } catch (err) {
      if (err instanceof ApiError && err.status === 400 && !Object.keys(err.fieldErrors).length) {
        setStage('invalid'); // token expired or already used
      } else if (err instanceof ApiError) {
        setErrors({ password: err.fieldErrors.password });
        setFormError(err.fieldErrors.password ? null : err.message);
      } else {
        setFormError('Something went wrong. Please try again.');
      }
    } finally {
      setBusy(false);
    }
  }

  if (stage === 'checking') return <Card title="Reset password"><p>Checking your link…</p></Card>;
  if (stage === 'invalid') {
    return <MessageCard title="Link not valid"
                        text="This password reset link is invalid or has expired. Please request a new one." />;
  }
  if (stage === 'done') {
    return <MessageCard title="Password changed" text="Your password has been updated. You can now log in." />;
  }

  return (
    <Card title="Choose a new password">
      <form onSubmit={onSubmit} noValidate>
        <Field label="New password" id="password" type="password" autoComplete="new-password" autoFocus
               value={password} onChange={setPassword} error={errors.password} />
        <Field label="Confirm new password" id="confirm" type="password" autoComplete="new-password"
               value={confirm} onChange={setConfirm} error={errors.confirm} />
        <FormError message={formError} />
        <SubmitButton busy={busy}>Change password</SubmitButton>
      </form>
    </Card>
  );
}
