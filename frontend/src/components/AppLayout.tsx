import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { PortfolioProvider, usePortfolios } from '../PortfolioContext';
import { portfolioLabel } from '../portfolios';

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
                  <option key={entry.portfolio.id} value={entry.portfolio.id}>{portfolioLabel(entry)}</option>
                ))}
              </select>
            </div>
          )}
          <NavLink to="/holdings">Holdings</NavLink>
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
