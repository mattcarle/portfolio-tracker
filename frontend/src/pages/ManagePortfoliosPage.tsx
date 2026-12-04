import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, type Portfolio } from '../api';
import { Card, Field, FormError } from '../components/ui';

interface TreeNode {
  portfolio: Portfolio;
  children: TreeNode[];
}

/** Builds the tree from the flat list; a portfolio whose parent is missing is treated as top level. */
function buildTree(list: Portfolio[]): TreeNode[] {
  const nodes = new Map<number, TreeNode>(list.map((p) => [p.id, { portfolio: p, children: [] }]));
  const roots: TreeNode[] = [];
  for (const node of nodes.values()) {
    const parent = node.portfolio.parentId === null ? undefined : nodes.get(node.portfolio.parentId);
    (parent ? parent.children : roots).push(node);
  }
  return roots;
}

/** Ids of a node and everything beneath it. */
function subtreeIds(node: TreeNode): Set<number> {
  const ids = new Set<number>([node.portfolio.id]);
  node.children.forEach((c) => subtreeIds(c).forEach((id) => ids.add(id)));
  return ids;
}

/** The add / edit form. `editing` is null when adding. */
interface FormState {
  editing: Portfolio | null;
  name: string;
  providerName: string;
  parentId: string; // '' = top level
  active: boolean;
}

export default function ManagePortfoliosPage() {
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [form, setForm] = useState<FormState | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState<number | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setPortfolios(await api.listPortfolios());
      setLoadError(null);
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : 'Could not load portfolios.');
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const tree = useMemo(() => buildTree(portfolios ?? []), [portfolios]);

  function findNode(id: number, nodes: TreeNode[] = tree): TreeNode | undefined {
    for (const n of nodes) {
      if (n.portfolio.id === id) return n;
      const found = findNode(id, n.children);
      if (found) return found;
    }
    return undefined;
  }

  function openAdd(parentId: number | null) {
    setFormError(null);
    setConfirmDelete(null);
    setForm({ editing: null, name: '', providerName: '', parentId: parentId === null ? '' : String(parentId), active: true });
  }

  function openEdit(p: Portfolio) {
    setFormError(null);
    setConfirmDelete(null);
    setForm({
      editing: p,
      name: p.name,
      providerName: p.providerName ?? '',
      parentId: p.parentId === null ? '' : String(p.parentId),
      active: p.active,
    });
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!form) return;
    const name = form.name.trim();
    if (!name) {
      setFormError('Enter a name for the portfolio.');
      return;
    }
    const input = {
      name,
      providerName: form.providerName.trim() || null,
      parentId: form.parentId === '' ? null : Number(form.parentId),
      active: form.active,
    };
    setSaving(true);
    setFormError(null);
    try {
      if (form.editing) await api.updatePortfolio(form.editing.id, input);
      else await api.createPortfolio(input);
      setForm(null);
      await load();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Could not save the portfolio.');
    } finally {
      setSaving(false);
    }
  }

  async function onDelete(id: number) {
    setActionError(null);
    try {
      await api.deletePortfolio(id);
      setConfirmDelete(null);
      if (form?.editing?.id === id) setForm(null);
      await load();
    } catch (err) {
      setConfirmDelete(null);
      setActionError(err instanceof Error ? err.message : 'Could not delete the portfolio.');
    }
  }

  // Parent choices for the form, indented by depth. When editing, the portfolio and its sub-portfolios are excluded.
  const parentOptions = useMemo(() => {
    const excluded = form?.editing ? subtreeIds(findNode(form.editing.id) ?? { portfolio: form.editing, children: [] }) : new Set<number>();
    const out: { id: number; label: string }[] = [];
    const walk = (nodes: TreeNode[], depth: number) => {
      for (const n of nodes) {
        if (excluded.has(n.portfolio.id)) continue;
        out.push({ id: n.portfolio.id, label: `${'   '.repeat(depth)}${n.portfolio.name}` });
        walk(n.children, depth + 1);
      }
    };
    walk(tree, 0);
    return out;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tree, form?.editing]);

  function renderNodes(nodes: TreeNode[]) {
    return (
      <ul className="tree">
        {nodes.map(({ portfolio: p, children }) => (
          <li key={p.id}>
            <div className="tree-row">
              <span className="tree-name">
                <strong>{p.name}</strong>
                {p.providerName && <span className="muted"> — {p.providerName}</span>}
                {!p.active && <span className="badge">Inactive</span>}
              </span>
              {confirmDelete === p.id ? (
                <span className="tree-actions">
                  <span>Delete{children.length === 0 ? ' (and its holdings and transactions)' : ''}?</span>
                  <button type="button" className="link-btn danger" onClick={() => void onDelete(p.id)}>Confirm</button>
                  <button type="button" className="link-btn" onClick={() => setConfirmDelete(null)}>Cancel</button>
                </span>
              ) : (
                <span className="tree-actions">
                  {children.length === 0 && (
                    <Link className="link-btn" to={`/portfolios/${p.id}`} aria-label={`Manage ${p.name}`}>Manage</Link>
                  )}
                  <button type="button" className="link-btn" onClick={() => openAdd(p.id)}
                          title="Add a sub-portfolio" aria-label={`Add a sub-portfolio to ${p.name}`}>Add sub</button>
                  <button type="button" className="link-btn" onClick={() => openEdit(p)}
                          aria-label={`Edit ${p.name}`}>Edit</button>
                  <button type="button" className="link-btn danger" onClick={() => { setActionError(null); setConfirmDelete(p.id); }}
                          aria-label={`Delete ${p.name}`}>Delete</button>
                </span>
              )}
            </div>
            {children.length > 0 && renderNodes(children)}
          </li>
        ))}
      </ul>
    );
  }

  return (
    <Card title="Portfolios" subtitle="Your portfolios, with any sub-portfolios nested beneath them." wide>
      <FormError message={loadError} />
      <FormError message={actionError} />

      {portfolios && portfolios.length === 0 && !form && <p className="muted">You have no portfolios yet.</p>}
      {portfolios && portfolios.length > 0 && renderNodes(tree)}

      {form ? (
        <form onSubmit={onSubmit} className="panel">
          <h2>{form.editing ? 'Edit portfolio' : 'New portfolio'}</h2>
          <Field label="Name" id="p-name" value={form.name} maxLength={200} autoFocus
                 onChange={(v) => setForm({ ...form, name: v })} />
          <Field label="Provider (optional)" id="p-provider" value={form.providerName} maxLength={200}
                 onChange={(v) => setForm({ ...form, providerName: v })} />
          <label htmlFor="p-parent">Parent portfolio</label>
          <select id="p-parent" value={form.parentId} onChange={(e) => setForm({ ...form, parentId: e.target.value })}>
            <option value="">(none — top level)</option>
            {parentOptions.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
          </select>
          <label className="check">
            <input type="checkbox" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />
            Active
          </label>
          <FormError message={formError} />
          <button className="btn" type="submit" disabled={saving}>{saving ? 'Please wait…' : 'Save'}</button>
          <button className="btn secondary" type="button" onClick={() => setForm(null)}>Cancel</button>
        </form>
      ) : (
        <button className="btn" type="button" onClick={() => openAdd(null)}>Add portfolio</button>
      )}

      <Link className="btn secondary" to="/portfolios">Back</Link>
    </Card>
  );
}
