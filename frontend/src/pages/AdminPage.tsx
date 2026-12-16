import { useEffect, useState, type FormEvent } from 'react';
import { useAuth } from '../auth/AuthContext';
import { api, type AdminUser } from '../api';
import { PencilIcon } from '../components/icons';
import { Card, FormError } from '../components/ui';
import SecurityLookupPage from './SecurityLookupPage';

type Tab = 'users' | 'securities';

const TABS: { value: Tab; label: string }[] = [
  { value: 'users', label: 'Users' },
  { value: 'securities', label: 'Securities' },
];

function UsersCard() {
  const [users, setUsers] = useState<AdminUser[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const { user: me } = useAuth();
  // the user being edited, with the values chosen so far
  const [editing, setEditing] = useState<{ user: AdminUser; active: boolean; admin: boolean } | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function onSave(e: FormEvent) {
    e.preventDefault();
    if (!editing) return;
    setSaving(true);
    setFormError(null);
    try {
      const saved = await api.updateUser(editing.user.id, { active: editing.active, role: editing.admin ? 'ADMIN' : 'USER' });
      setUsers((all) => (all ?? []).map((u) => (u.id === saved.id ? saved : u)));
      setEditing(null);
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Could not save the user.');
    } finally {
      setSaving(false);
    }
  }

  useEffect(() => {
    api.listUsers().then(setUsers).catch((e) => setError(e instanceof Error ? e.message : 'Failed to load users'));
  }, []);

  return (
    <Card title="Users" subtitle="Users of this installation." wide as="section">
      <FormError message={error} />
      {!error && users === null && <p className="muted">Loading…</p>}
      {users && (
        <div className="table-scroll">
        <table>
          <thead>
            <tr><th>User name</th><th>Role</th><th>Active</th><th>Created</th><th /></tr>
          </thead>
          <tbody>
            {users.map((u) => (
              <tr key={u.id}>
                <td>{u.username}</td>
                <td>{u.role}</td>
                <td>{u.active ? 'Yes' : 'No'}</td>
                <td>{new Date(u.createdAt).toLocaleString()}</td>
                <td>
                  <button type="button" className="icon-btn" title={`Edit ${u.username}`} aria-label={`Edit ${u.username}`}
                          onClick={() => { setFormError(null); setEditing({ user: u, active: u.active, admin: u.role === 'ADMIN' }); }}>
                    <PencilIcon />
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        </div>
      )}
      {editing && (
        <form onSubmit={onSave} className="panel">
          <h2>Edit {editing.user.username}</h2>
          {/* an administrator cannot lock themselves out */}
          {(() => {
            const self = me?.username.toLowerCase() === editing.user.username.toLowerCase();
            return (
              <>
                <label className="check">
                  <input type="checkbox" checked={editing.active} disabled={self}
                         onChange={(e) => setEditing({ ...editing, active: e.target.checked })} />
                  Active
                </label>
                <label className="check">
                  <input type="checkbox" checked={editing.admin} disabled={self}
                         onChange={(e) => setEditing({ ...editing, admin: e.target.checked })} />
                  Admin
                </label>
                {self && <p className="muted">You cannot deactivate your own account or remove your own admin role.</p>}
              </>
            );
          })()}
          <FormError message={formError} />
          <button className="btn" type="submit" disabled={saving}>{saving ? 'Please wait…' : 'Save'}</button>
          <button className="btn secondary" type="button" onClick={() => setEditing(null)}>Cancel</button>
        </form>
      )}
    </Card>
  );
}

/** The administrator's page: the users, and the securities (tracked securities and prices, lookup and exchange rates). */
export default function AdminPage() {
  const [tab, setTab] = useState<Tab>('users');

  return (
    <div className="stack has-wider">
      <div className="admin-tabs">
        <div className="tabs" role="tablist" aria-label="Admin">
          {TABS.map((t) => (
            <button key={t.value} type="button" role="tab" id={`admin-tab-${t.value}`} aria-selected={tab === t.value}
                    className={tab === t.value ? 'tab active' : 'tab'} onClick={() => setTab(t.value)}>
              {t.label}
            </button>
          ))}
        </div>
      </div>
      {tab === 'users' ? <UsersCard /> : <SecurityLookupPage />}
    </div>
  );
}
