import { useLocation } from 'react-router-dom';
import { loginUrl } from '../api';
import { Card } from '../components/ui';

export default function LoginPage() {
  const location = useLocation();
  const failed = new URLSearchParams(location.search).has('error');
  return (
    <Card title="Login">
      <p>Sign in with your carle7.com account to continue.</p>
      {failed && <p className="error" role="alert">Sign-in failed. Please try again.</p>}
      <a className="btn" href={loginUrl}>Sign in</a>
    </Card>
  );
}
