import { Navigate, Route, Routes } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import { Card } from './components/ui';
import CashPage from './pages/CashPage';
import ForgotPasswordPage from './pages/ForgotPasswordPage';
import HoldingsPage from './pages/HoldingsPage';
import HomePage from './pages/HomePage';
import LoginPage from './pages/LoginPage';
import ManagePortfolioPage from './pages/ManagePortfolioPage';
import PortfoliosPage from './pages/PortfoliosPage';
import RegisterPage from './pages/RegisterPage';
import ResetPasswordPage from './pages/ResetPasswordPage';
import SecurityLookupPage from './pages/SecurityLookupPage';
import SetupPage from './pages/SetupPage';
import TradesPage from './pages/TradesPage';
import VerifyPage from './pages/VerifyPage';

export default function App() {
  const { loading, error, setupRequired, user, refresh } = useAuth();

  if (loading) {
    return <Card title="Portfolio Tracker"><p>Loading…</p></Card>;
  }
  if (error) {
    return (
      <Card title="Portfolio Tracker">
        <p className="error" role="alert">{error}</p>
        <button className="btn" type="button" onClick={() => void refresh()}>Try again</button>
      </Card>
    );
  }

  // First run: nothing else is reachable until the admin password has been set.
  if (setupRequired) {
    return (
      <Routes>
        <Route path="/setup" element={<SetupPage />} />
        <Route path="*" element={<Navigate to="/setup" replace />} />
      </Routes>
    );
  }

  // Pages for visitors who are not logged in bounce to /home once logged in.
  const publicOnly = (page: JSX.Element) => (user ? <Navigate to="/home" replace /> : page);

  return (
    <Routes>
      <Route path="/" element={<Navigate to={user ? '/home' : '/login'} replace />} />
      <Route path="/login" element={publicOnly(<LoginPage />)} />
      <Route path="/register" element={publicOnly(<RegisterPage />)} />
      <Route path="/forgot-password" element={publicOnly(<ForgotPasswordPage />)} />
      {/* Reachable whether or not someone is logged in (they arrive from an email link). */}
      <Route path="/verify" element={<VerifyPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />
      <Route path="/home" element={user ? <HomePage /> : <Navigate to="/login" replace />} />
      <Route path="/securities" element={user ? <SecurityLookupPage /> : <Navigate to="/login" replace />} />
      <Route path="/portfolios" element={user ? <PortfoliosPage /> : <Navigate to="/login" replace />} />
      <Route path="/portfolios/:id" element={user ? <ManagePortfolioPage /> : <Navigate to="/login" replace />} />
      <Route path="/portfolios/:id/cash" element={user ? <CashPage /> : <Navigate to="/login" replace />} />
      <Route path="/portfolios/:id/trades" element={user ? <TradesPage /> : <Navigate to="/login" replace />} />
      <Route path="/holdings" element={user ? <HoldingsPage /> : <Navigate to="/login" replace />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
