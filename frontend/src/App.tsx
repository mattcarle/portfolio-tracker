import { Navigate, Outlet, Route, Routes } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import AppLayout from './components/AppLayout';
import { Card } from './components/ui';
import AdminPage from './pages/AdminPage';
import LoginPage from './pages/LoginPage';
import HoldingsPage from './pages/HoldingsPage';
import PortfoliosPage from './pages/PortfoliosPage';
import TransactionsPage from './pages/TransactionsPage';

/** Centres a single card on the page; for the pages that have no navigation bar. */
function Centered({ children }: { children?: JSX.Element }) {
  return <div className="centered">{children ?? <Outlet />}</div>;
}

export default function App() {
  const { loading, error, user, refresh } = useAuth();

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

  // Pages for visitors who are not logged in bounce to the portfolios once logged in.
  const publicOnly = (page: JSX.Element) => (user ? <Navigate to="/holdings" replace /> : page);

  return (
    <Routes>
      <Route path="/" element={<Navigate to={user ? '/holdings' : '/login'} replace />} />

      <Route element={<Centered />}>
        <Route path="/login" element={publicOnly(<LoginPage />)} />
      </Route>

      {/* Logged-in pages, under the navigation bar. */}
      <Route element={user ? <AppLayout /> : <Navigate to="/login" replace />}>
        <Route path="/holdings" element={<HoldingsPage />} />
        <Route path="/portfolios" element={<PortfoliosPage />} />
        <Route path="/transactions" element={<TransactionsPage />} />
        {/* the securities are now a tab of the admin page */}
        <Route path="/securities" element={<Navigate to="/admin" replace />} />
        <Route path="/admin" element={user?.role === 'ADMIN' ? <AdminPage /> : <Navigate to="/holdings" replace />} />
      </Route>

      {/* The old home page is now the holdings page. */}
      <Route path="/home" element={<Navigate to="/holdings" replace />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
