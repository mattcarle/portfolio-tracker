import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Card, MessageCard } from '../components/ui';

type Result = { kind: 'working' } | { kind: 'ok'; text: string } | { kind: 'fail'; text: string };

export default function VerifyPage() {
  const [params] = useSearchParams();
  const token = params.get('token') ?? '';
  const [result, setResult] = useState<Result>({ kind: 'working' });
  const started = useRef(false);

  useEffect(() => {
    // The token is single-use, so make sure only one request is sent (StrictMode runs effects twice in dev).
    if (started.current) return;
    started.current = true;
    if (!token) {
      setResult({ kind: 'fail', text: 'This verification link is invalid or has expired. Register again to get a new one.' });
      return;
    }
    api.verify(token)
      .then(() => setResult({ kind: 'ok', text: 'Your account is now active. You can log in.' }))
      .catch((err) =>
        setResult({
          kind: 'fail',
          text: err instanceof ApiError && err.status === 400
            ? 'This verification link is invalid or has expired. Register again to get a new one.'
            : 'We could not verify your email just now. Please try the link again.',
        }));
  }, [token]);

  if (result.kind === 'working') return <Card title="Verifying your email"><p>One moment…</p></Card>;
  return <MessageCard title={result.kind === 'ok' ? 'Email verified' : 'Link not valid'} text={result.text} />;
}
