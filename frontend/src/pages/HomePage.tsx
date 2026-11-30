import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, type AdminUser } from '../api';
import { useAuth } from '../auth/AuthContext';
import { Card } from '../components/ui';

export default function HomePage() {
  const { user, logout } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const [users, setUsers] = useState<AdminUser[] | null>(null);
  const [usersError, setUsersError] = useState<string | null>(null);

  useEffect(() => {
    if (!isAdmin) return;
    api.listUsers().then(setUsers).catch((e) => setUsersError(e instanceof Error ? e.message : 'Failed to load users'));
  }, [isAdmin]);

  return (
    <Card title="Portfolio Tracker" wide={isAdmin}>
      <p>
        Signed in as <strong>{user?.username}</strong>{' '}
        <span className="muted">({isAdmin ? 'admin' : 'standard user'})</span>
      </p>

      {isAdmin && (
        <section>
          <h2>Users</h2>
          {usersError && <p className="error">{usersError}</p>}
          {users && (
            <table>
              <thead>
                <tr><th>User name</th><th>Role</th><th>Active</th><th>Created</th></tr>
              </thead>
              <tbody>
                {users.map((u) => (
                  <tr key={u.id}>
                    <td>{u.username}</td>
                    <td>{u.role}</td>
                    <td>{u.active ? 'Yes' : 'No'}</td>
                    <td>{new Date(u.createdAt).toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      )}

      <Link className="btn" to="/portfolios">Portfolios</Link>
      <Link className="btn" to="/holdings">Holdings</Link>
      <Link className="btn" to="/cash">Cash</Link>
      <Link className="btn" to="/trades">Trades</Link>
      <Link className="btn" to="/securities">Security Lookup</Link>
      <button className="btn" type="button" onClick={() => void logout()}>Log out</button>
    </Card>
  );
}
