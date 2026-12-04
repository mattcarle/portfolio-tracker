import { useState, type FormEvent } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../api';
import { useAuth } from '../auth/AuthContext';
import { Card, Field, FormError, SubmitButton } from '../components/ui';

export default function LoginPage() {
  const { login } = useAuth();
  const location = useLocation();
  const notice = (location.state as { notice?: string } | null)?.notice;
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await login(username.trim(), password);
      // On success AuthContext now has a user, and the router redirects to /portfolios.
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Something went wrong. Please try again.');
      setBusy(false);
    }
  }

  return (
    <Card title="Login">
      {notice && <p className="notice">{notice}</p>}
      <form onSubmit={onSubmit}>
        <Field label="User name" id="username" type="text" autoComplete="username" autoFocus required
               value={username} onChange={setUsername} />
        <Field label="Password" id="password" type="password" autoComplete="current-password" required
               value={password} onChange={setPassword} />
        <FormError message={error} />
        <SubmitButton busy={busy}>Login</SubmitButton>
      </form>
      <div className="links">
        <Link to="/register">Register</Link>
        <Link to="/forgot-password">Forgot password?</Link>
      </div>
    </Card>
  );
}
