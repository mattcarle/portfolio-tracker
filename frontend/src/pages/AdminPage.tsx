import { useEffect, useState } from 'react';
import { api, type AdminUser } from '../api';
import { Card, FormError } from '../components/ui';

export default function AdminPage() {
  const [users, setUsers] = useState<AdminUser[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.listUsers().then(setUsers).catch((e) => setError(e instanceof Error ? e.message : 'Failed to load users'));
  }, []);

  return (
    <Card title="Admin" subtitle="Users of this installation." wide>
      <FormError message={error} />
      {!error && users === null && <p className="muted">Loading…</p>}
      {users && (
        <div className="table-scroll">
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
        </div>
      )}
    </Card>
  );
}
