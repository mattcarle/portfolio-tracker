import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

/** The page frame for logged-in users: a navigation bar along the top, with the current page beneath it. */
export default function AppLayout() {
  const { user, logout } = useAuth();
  const isAdmin = user?.role === 'ADMIN';

  return (
    <div className="app">
      <header className="navbar">
        <nav aria-label="Main">
          <span className="brand">Portfolio Tracker</span>
          <NavLink to="/portfolios">Portfolios</NavLink>
          <NavLink to="/transactions">Transactions</NavLink>
          <NavLink to="/securities">Securities</NavLink>
          {isAdmin && <NavLink to="/admin">Admin</NavLink>}
          <button
            type="button"
            className="nav-logout"
            title={`Log out ${user?.username}`}
            aria-label={`Log out ${user?.username}`}
            onClick={() => void logout()}
          >
            Log out
          </button>
        </nav>
      </header>
      <div className="app-main">
        <Outlet />
      </div>
    </div>
  );
}
