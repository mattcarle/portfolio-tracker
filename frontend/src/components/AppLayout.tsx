import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { PortfolioProvider, usePortfolios } from '../PortfolioContext';
import { indentedLabel } from '../portfolios';
import { LogOutIcon } from './icons';

/** The page frame for logged-in users: a navigation bar along the top, with the current page beneath it. */
export default function AppLayout() {
  return (
    <PortfolioProvider>
      <Frame />
    </PortfolioProvider>
  );
}

function Frame() {
  const { user, logout } = useAuth();
  const { entries, selected, select } = usePortfolios();
  const isAdmin = user?.role === 'ADMIN';

  return (
    <div className="app">
      <header className="navbar">
        <nav aria-label="Main">
          <span className="brand">Portfolio Tracker</span>
          {entries.length > 0 && (
            <div className="nav-portfolio">
              <label htmlFor="nav-portfolio">Portfolio</label>
              <select id="nav-portfolio" value={selected?.id ?? ''} onChange={(e) => select(Number(e.target.value))}>
                {entries.map((entry) => (
                  <option key={entry.portfolio.id} value={entry.portfolio.id}>{indentedLabel(entry)}</option>
                ))}
              </select>
            </div>
          )}
          <NavLink to="/holdings">Overview</NavLink>
          <NavLink to="/portfolios">Portfolios</NavLink>
          <NavLink to="/transactions">Transactions</NavLink>
          {isAdmin && <NavLink to="/admin">Admin</NavLink>}
          <button
            type="button"
            className="nav-logout"
            title="Log out"
            aria-label={`Log out ${user?.username}`}
            onClick={() => void logout()}
          >
            <LogOutIcon size={18} />
            <span className="nav-user">{user?.firstName || user?.username}</span>
          </button>
        </nav>
      </header>
      <div className="app-main">
        <Outlet />
      </div>
    </div>
  );
}
