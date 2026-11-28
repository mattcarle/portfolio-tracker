import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Card, Field, FormError, MessageCard, SubmitButton } from '../components/ui';
import { validateConfirm, validateEmail, validatePassword } from '../validation';

export default function RegisterPage() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [errors, setErrors] = useState<Record<string, string | undefined>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const found = {
      email: validateEmail(email),
      password: validatePassword(password),
      confirm: validateConfirm(password, confirm),
    };
    setErrors(found);
    setFormError(null);
    if (found.email || found.password || found.confirm) return;

    setBusy(true);
    try {
      await api.register(email.trim(), password);
      setDone(true);
    } catch (err) {
      if (err instanceof ApiError) {
        setErrors({ email: err.fieldErrors.email, password: err.fieldErrors.password });
        setFormError(Object.keys(err.fieldErrors).length ? null : err.message);
      } else {
        setFormError('Something went wrong. Please try again.');
      }
    } finally {
      setBusy(false);
    }
  }

  if (done) {
    return (
      <MessageCard
        title="Check your email"
        text="If that address can be registered, we've sent a verification link to it. Open the link to activate your account."
      />
    );
  }

  return (
    <Card title="Register" subtitle="Your user name is your email address. We'll send a verification link to it.">
      <form onSubmit={onSubmit} noValidate>
        <Field label="User name (email address)" id="email" type="email" autoComplete="email" autoFocus
               value={email} onChange={setEmail} error={errors.email} />
        <Field label="Password" id="password" type="password" autoComplete="new-password"
               value={password} onChange={setPassword} error={errors.password} />
        <Field label="Confirm password" id="confirm" type="password" autoComplete="new-password"
               value={confirm} onChange={setConfirm} error={errors.confirm} />
        <FormError message={formError} />
        <SubmitButton busy={busy}>Register</SubmitButton>
      </form>
      <div className="links"><Link to="/login">Back to login</Link></div>
    </Card>
  );
}
