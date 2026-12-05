import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, type Portfolio } from '../api';
import { BinIcon, MoveIcon, PencilIcon, PlusIcon } from '../components/icons';
import { Card, ConfirmDialog, Field, FormError } from '../components/ui';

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
  description: string;
  parentId: string; // '' = top level
  active: boolean;
}

export default function ManagePortfoliosPage() {
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [form, setForm] = useState<FormState | null>(null);
  // the portfolio being moved, and the id of the parent chosen for it ('' = top level)
  const [moving, setMoving] = useState<{ portfolio: Portfolio; parentId: string } | null>(null);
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
    setMoving(null);
    setConfirmDelete(null);
    setForm({ editing: null, name: '', description: '', parentId: parentId === null ? '' : String(parentId), active: true });
  }

  function openMove(p: Portfolio) {
    setFormError(null);
    setConfirmDelete(null);
    setForm(null);
    setMoving({ portfolio: p, parentId: p.parentId === null ? '' : String(p.parentId) });
  }

  function openEdit(p: Portfolio) {
    setFormError(null);
    setMoving(null);
    setConfirmDelete(null);
    setForm({
      editing: p,
      name: p.name,
      description: p.description ?? '',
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
      description: form.description.trim() || null,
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

  async function onMove(e: FormEvent) {
    e.preventDefault();
    if (!moving) return;
    const { portfolio: p, parentId } = moving;
    setSaving(true);
    setFormError(null);
    try {
      await api.updatePortfolio(p.id, {
        name: p.name, description: p.description, active: p.active, parentId: parentId === '' ? null : Number(parentId),
      });
      setMoving(null);
      await load();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Could not move the portfolio.');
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
      if (moving?.portfolio.id === id) setMoving(null);
      await load();
    } catch (err) {
      setConfirmDelete(null);
      setActionError(err instanceof Error ? err.message : 'Could not delete the portfolio.');
    }
  }

  /** Every portfolio except those given, depth first and indented by depth, for the Move drop-down. */
  function parentChoices(excluded: Set<number>) {
    const out: { id: number; label: string }[] = [];
    const walk = (nodes: TreeNode[], depth: number) => {
      for (const n of nodes) {
        if (excluded.has(n.portfolio.id)) continue;
        out.push({ id: n.portfolio.id, label: `${'    '.repeat(depth)}${n.portfolio.name}` });
        walk(n.children, depth + 1);
      }
    };
    walk(tree, 0);
    return out;
  }

  // A portfolio cannot be moved under itself or anything beneath it, which would cut it off from the tree.
  const moveOptions = moving
    ? parentChoices(subtreeIds(findNode(moving.portfolio.id) ?? { portfolio: moving.portfolio, children: [] }))
    : [];

  function renderNodes(nodes: TreeNode[]) {
    return (
      <ul className="tree">
        {nodes.map(({ portfolio: p, children }) => (
          <li key={p.id}>
            <div className="tree-row">
              <span className="tree-name">
                <strong>{p.name}</strong>
                {p.description && <span className="muted"> — {p.description}</span>}
                {!p.active && <span className="badge">Inactive</span>}
              </span>
              <span className="tree-actions">
                <button type="button" className="icon-btn" onClick={() => openAdd(p.id)}
                        title="Add a sub-portfolio" aria-label={`Add a sub-portfolio to ${p.name}`}>
                  <PlusIcon />
                </button>
                <button type="button" className="icon-btn" onClick={() => openMove(p)}
                        title="Move portfolio" aria-label={`Move ${p.name}`}>
                  <MoveIcon />
                </button>
                <button type="button" className="icon-btn" onClick={() => openEdit(p)}
                        title="Edit portfolio details" aria-label={`Edit details of ${p.name}`}>
                  <PencilIcon />
                </button>
                {/* a portfolio with sub-portfolios cannot be deleted until they are */}
                <button type="button" className="icon-btn danger" disabled={children.length > 0}
                        onClick={() => { setActionError(null); setConfirmDelete(p.id); }}
                        title="Delete portfolio" aria-label={`Delete ${p.name}`}>
                  <BinIcon />
                </button>
              </span>
            </div>
            {children.length > 0 && renderNodes(children)}
          </li>
        ))}
      </ul>
    );
  }

  const parentName = form && form.parentId !== '' ? findNode(Number(form.parentId))?.portfolio.name : undefined;
  const formHeading = form?.editing ? 'Edit portfolio'
    : parentName !== undefined ? `New ${parentName} Portfolio` : 'New Portfolio (top-level)';

  return (
    <Card title="Portfolios" subtitle="Your portfolios, with any sub-portfolios nested beneath them." wide>
      <FormError message={loadError} />
      <FormError message={actionError} />

      {portfolios && portfolios.length === 0 && !form && <p className="muted">You have no portfolios yet.</p>}
      {portfolios && portfolios.length > 0 && renderNodes(tree)}

      {moving ? (
        <form onSubmit={onMove} className="panel">
          <h2>Move {moving.portfolio.name}</h2>
          <label htmlFor="p-new-parent">New Parent Portfolio</label>
          <select id="p-new-parent" value={moving.parentId} autoFocus
                  onChange={(e) => setMoving({ ...moving, parentId: e.target.value })}>
            <option value="">Top Level</option>
            {moveOptions.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
          </select>
          <FormError message={formError} />
          <button className="btn" type="submit" disabled={saving}>{saving ? 'Please wait…' : 'Move'}</button>
          <button className="btn secondary" type="button" onClick={() => setMoving(null)}>Cancel</button>
        </form>
      ) : form ? (
        <form onSubmit={onSubmit} className="panel">
          <h2>{formHeading}</h2>
          <Field label="Name" id="p-name" value={form.name} maxLength={200} autoFocus
                 onChange={(v) => setForm({ ...form, name: v })} />
          <Field label="Description (optional)" id="p-description" value={form.description} maxLength={200}
                 onChange={(v) => setForm({ ...form, description: v })} />
          {/* the parent is chosen by the + button when adding, and changed with Move */}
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

      <ConfirmDialog
        open={confirmDelete !== null}
        title="Delete portfolio"
        confirmLabel="Delete"
        danger
        onConfirm={() => { if (confirmDelete !== null) void onDelete(confirmDelete); }}
        onCancel={() => setConfirmDelete(null)}
      >
        <p>
          Delete <strong>{confirmDelete !== null && findNode(confirmDelete)?.portfolio.name}</strong>? Its holdings
          and transactions will be deleted too. This cannot be undone.
        </p>
      </ConfirmDialog>

      {!form && !moving && <Link className="btn secondary" to="/portfolios">Back</Link>}
    </Card>
  );
}
