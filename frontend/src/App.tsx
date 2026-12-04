import { Navigate, Outlet, Route, Routes } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import AppLayout from './components/AppLayout';
import { Card } from './components/ui';
import AdminPage from './pages/AdminPage';
import CashPage from './pages/CashPage';
import ForgotPasswordPage from './pages/ForgotPasswordPage';
import LoginPage from './pages/LoginPage';
import ManagePortfolioPage from './pages/ManagePortfolioPage';
import ManagePortfoliosPage from './pages/ManagePortfoliosPage';
import PortfoliosPage from './pages/PortfoliosPage';
import RegisterPage from './pages/RegisterPage';
import ResetPasswordPage from './pages/ResetPasswordPage';
import SecurityLookupPage from './pages/SecurityLookupPage';
import SetupPage from './pages/SetupPage';
import TradesPage from './pages/TradesPage';
import TransactionsPage from './pages/TransactionsPage';
import VerifyPage from './pages/VerifyPage';

/** Centres a single card on the page; for the pages that have no navigation bar. */
function Centered({ children }: { children?: JSX.Element }) {
  return <div className="centered">{children ?? <Outlet />}</div>;
}

export default function App() {
  const { loading, error, setupRequired, user, refresh } = useAuth();

  if (loading) {
    return <Centered><Card title="Portfolio Tracker"><p>Loading…</p></Card></Centered>;
  }
  if (error) {
    return (
      <Centered>
        <Card title="Portfolio Tracker">
          <p className="error" role="alert">{error}</p>
          <button className="btn" type="button" onClick={() => void refresh()}>Try again</button>
        </Card>
      </Centered>
    );
  }

  // First run: nothing else is reachable until the admin password has been set.
  if (setupRequired) {
    return (
      <Routes>
        <Route element={<Centered />}>
          <Route path="/setup" element={<SetupPage />} />
        </Route>
        <Route path="*" element={<Navigate to="/setup" replace />} />
      </Routes>
    );
  }

  // Pages for visitors who are not logged in bounce to the portfolios once logged in.
  const publicOnly = (page: JSX.Element) => (user ? <Navigate to="/portfolios" replace /> : page);

  return (
    <Routes>
      <Route path="/" element={<Navigate to={user ? '/portfolios' : '/login'} replace />} />

      <Route element={<Centered />}>
        <Route path="/login" element={publicOnly(<LoginPage />)} />
        <Route path="/register" element={publicOnly(<RegisterPage />)} />
        <Route path="/forgot-password" element={publicOnly(<ForgotPasswordPage />)} />
        {/* Reachable whether or not someone is logged in (they arrive from an email link). */}
        <Route path="/verify" element={<VerifyPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
      </Route>

      {/* Logged-in pages, under the navigation bar. */}
      <Route element={user ? <AppLayout /> : <Navigate to="/login" replace />}>
        <Route path="/portfolios" element={<PortfoliosPage />} />
        <Route path="/portfolios/manage" element={<ManagePortfoliosPage />} />
        <Route path="/portfolios/:id" element={<ManagePortfolioPage />} />
        <Route path="/portfolios/:id/cash" element={<CashPage />} />
        <Route path="/portfolios/:id/trades" element={<TradesPage />} />
        <Route path="/transactions" element={<TransactionsPage />} />
        <Route path="/securities" element={<SecurityLookupPage />} />
        <Route path="/admin" element={user?.role === 'ADMIN' ? <AdminPage /> : <Navigate to="/portfolios" replace />} />
      </Route>

      {/* The old home and holdings pages are now the portfolios page. */}
      <Route path="/home" element={<Navigate to="/portfolios" replace />} />
      <Route path="/holdings" element={<Navigate to="/portfolios" replace />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
