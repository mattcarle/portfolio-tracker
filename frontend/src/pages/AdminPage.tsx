import { useEffect, useState, type FormEvent } from 'react';
import { useAuth } from '../auth/AuthContext';
import { api, type AdminUser, type DayName, type DemoStatus } from '../api';
import { PencilIcon } from '../components/icons';
import { Card, ConfirmDialog, FormError } from '../components/ui';
import SecurityLookupPage from './SecurityLookupPage';

type Tab = 'users' | 'securities' | 'demo';

const TABS: { value: Tab; label: string }[] = [
  { value: 'users', label: 'Users' },
  { value: 'securities', label: 'Securities' },
  { value: 'demo', label: 'Demo' },
];

function UsersCard() {
  const [users, setUsers] = useState<AdminUser[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const { user: me } = useAuth();
  // the user being edited, with the values chosen so far
  const [editing, setEditing] = useState<{ user: AdminUser; active: boolean } | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function onSave(e: FormEvent) {
    e.preventDefault();
    if (!editing) return;
    setSaving(true);
    setFormError(null);
    try {
      const saved = await api.updateUser(editing.user.id, { active: editing.active });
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
                          onClick={() => { setFormError(null); setEditing({ user: u, active: u.active }); }}>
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
                {self && <p className="muted">You cannot deactivate your own account.</p>}
                <p className="muted">Roles are managed at the identity provider.</p>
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

const DAYS: { value: DayName; label: string }[] = [
  { value: 'MONDAY', label: 'Mon' }, { value: 'TUESDAY', label: 'Tue' }, { value: 'WEDNESDAY', label: 'Wed' },
  { value: 'THURSDAY', label: 'Thu' }, { value: 'FRIDAY', label: 'Fri' }, { value: 'SATURDAY', label: 'Sat' },
  { value: 'SUNDAY', label: 'Sun' },
];

function when(iso: string | null): string {
  return iso ? new Date(iso).toLocaleString() : 'never';
}

/**
 * The Demo account: the template its data is restored from, restoring it now, and when it is restored automatically.
 * Both overwrites ask for confirmation first.
 */
function DemoCard() {
  const [status, setStatus] = useState<DemoStatus | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [days, setDays] = useState<DayName[]>([]);
  const [time, setTime] = useState('03:00');
  const [confirm, setConfirm] = useState<'template' | 'restore' | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  function show(s: DemoStatus) {
    setStatus(s);
    setDays(s.restoreDays);
    setTime(s.restoreTime);
  }

  useEffect(() => {
    api.demoStatus().then(show).catch((e) => setError(e instanceof Error ? e.message : 'Failed to load the Demo settings'));
  }, []);

  async function run(action: () => Promise<DemoStatus>, done: string) {
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      show(await action());
      setMessage(done);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'That did not work.');
    } finally {
      setBusy(false);
      setConfirm(null);
    }
  }

  function toggle(day: DayName) {
    setDays((all) => (all.includes(day) ? all.filter((d) => d !== day) : [...all, day]));
  }

  const scheduleChanged = status !== null
    && (time !== status.restoreTime || days.length !== status.restoreDays.length || days.some((d) => !status.restoreDays.includes(d)));

  return (
    <Card title="Demo account" wide as="section"
          subtitle="Anyone can try the app as the Demo user without registering. Its data is reset from the Demo Template.">
      <FormError message={error} />
      {message && <p className="muted" role="status">{message}</p>}
      {!error && status === null && <p className="muted">Loading…</p>}
      {status && (
        <>
          <p>
            Demo user: <strong>{status.demoEmail}</strong>{' '}
            {status.demoUserExists ? '' : '(not created yet: it is created the first time its data is restored)'}
            <br />
            Demo Template last updated: {status.templateExists ? when(status.templateUpdatedAt) : 'no template yet'}
            <br />
            Demo data last restored: {when(status.lastRestoredAt)}
          </p>
          <div className="panel">
            <h2>Template and restore</h2>
            <button type="button" className="btn" disabled={busy} onClick={() => setConfirm('template')}>
              Use Current Data as Template
            </button>{' '}
            <button type="button" className="btn" disabled={busy || !status.templateExists} onClick={() => setConfirm('restore')}>
              Restore Demo Data Now
            </button>
          </div>
          <form className="panel" onSubmit={(e) => { e.preventDefault(); run(() => api.setDemoSchedule({ days, time }), 'Schedule saved.'); }}>
            <h2>Restore Demo Data schedule</h2>
            <fieldset className="check-list">
              <legend>Days</legend>
              {DAYS.map((d) => (
                <label key={d.value} className="check">
                  <input type="checkbox" checked={days.includes(d.value)} onChange={() => toggle(d.value)} />
                  {d.label}
                </label>
              ))}
            </fieldset>
            <label>
              Time of day (London time)
              <input type="time" value={time} required onChange={(e) => setTime(e.target.value)} />
            </label>
            {days.length === 0 && <p className="muted">No days chosen: the Demo data is never restored automatically.</p>}
            <button className="btn" type="submit" disabled={busy || !scheduleChanged || !time}>Save schedule</button>
          </form>
        </>
      )}
      <ConfirmDialog open={confirm === 'template'} title="Use current data as template?" confirmLabel="Overwrite template" danger
                     onCancel={() => setConfirm(null)}
                     onConfirm={() => run(api.useCurrentDataAsDemoTemplate, 'The Demo Template now holds your data.')}>
        <p>Are you sure? All data in the Demo Template will be overwritten with your portfolios, holdings, transactions and cash.</p>
      </ConfirmDialog>
      <ConfirmDialog open={confirm === 'restore'} title="Restore Demo data now?" confirmLabel="Restore Demo data" danger
                     onCancel={() => setConfirm(null)}
                     onConfirm={() => run(api.restoreDemoData, 'The Demo data was restored from the template.')}>
        <p>Are you sure? All data of the Demo user will be overwritten with the Demo Template, and securities, prices and exchange rates that only the Demo user added will be deleted.</p>
      </ConfirmDialog>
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
      {tab === 'users' ? <UsersCard /> : tab === 'demo' ? <DemoCard /> : <SecurityLookupPage />}
    </div>
  );
}
