import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { useAuth } from '../auth/AuthContext';
import { Card, Field, FormError, SubmitButton } from '../components/ui';
import { validateConfirm, validatePassword } from '../validation';

export default function SetupPage() {
  const { refresh } = useAuth();
  const navigate = useNavigate();
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [errors, setErrors] = useState<Record<string, string | undefined>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const found = { password: validatePassword(password), confirm: validateConfirm(password, confirm) };
    setErrors(found);
    setFormError(null);
    if (found.password || found.confirm) return;

    setBusy(true);
    try {
      await api.setup(password);
      await refresh(); // setup is complete: the app now shows the normal start screen
      navigate('/login', { replace: true, state: { notice: "Admin account created. Please log in as 'admin'." } });
    } catch (err) {
      if (err instanceof ApiError) {
        setErrors({ password: err.fieldErrors.password });
        setFormError(err.fieldErrors.password ? null : err.message);
      } else {
        setFormError('Something went wrong. Please try again.');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card title="Welcome - first-time setup" subtitle="There are no users yet. Choose a password for the admin account.">
      <form onSubmit={onSubmit} noValidate>
        <Field label="User name" id="username" type="text" value="admin" onChange={() => {}} disabled />
        <Field label="Admin password" id="password" type="password" autoComplete="new-password" autoFocus
               value={password} onChange={setPassword} error={errors.password} />
        <Field label="Confirm password" id="confirm" type="password" autoComplete="new-password"
               value={confirm} onChange={setConfirm} error={errors.confirm} />
        <FormError message={formError} />
        <SubmitButton busy={busy}>Create admin account</SubmitButton>
      </form>
    </Card>
  );
}
