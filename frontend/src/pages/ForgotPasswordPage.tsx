import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Card, Field, FormError, MessageCard, SubmitButton } from '../components/ui';
import { validateEmail } from '../validation';

export default function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | undefined>();
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [sentMessage, setSentMessage] = useState<string | null>(null);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const found = validateEmail(email);
    setError(found);
    setFormError(null);
    if (found) return;

    setBusy(true);
    try {
      const result = await api.forgotPassword(email.trim());
      setSentMessage(result.message);
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setError(err.message); // "No user found"
      } else if (err instanceof ApiError) {
        setError(err.fieldErrors.email);
        setFormError(err.fieldErrors.email ? null : err.message);
      } else {
        setFormError('Something went wrong. Please try again.');
      }
    } finally {
      setBusy(false);
    }
  }

  if (sentMessage) return <MessageCard title="Check your email" text={sentMessage} />;

  return (
    <Card title="Forgot password" subtitle="Enter your email address and we'll send you a link to choose a new password.">
      <form onSubmit={onSubmit} noValidate>
        <Field label="Email address" id="email" type="email" autoComplete="email" autoFocus
               value={email} onChange={setEmail} error={error} />
        <FormError message={formError} />
        <SubmitButton busy={busy}>Send reset link</SubmitButton>
      </form>
      <div className="links"><Link to="/login">Back to login</Link></div>
    </Card>
  );
}
