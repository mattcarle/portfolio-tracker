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

      <Link className="btn" to="/securities">Security Lookup</Link>
      {/* Swagger UI is served by the backend, reachable only via the dev proxy (not behind Caddy). */}
      {import.meta.env.DEV && (
        <a className="btn secondary" href="/swagger-ui.html">API documentation (Swagger UI)</a>
      )}
      <button className="btn" type="button" onClick={() => void logout()}>Log out</button>
    </Card>
  );
}
