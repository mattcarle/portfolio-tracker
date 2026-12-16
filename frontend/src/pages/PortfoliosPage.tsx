import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, type Portfolio } from '../api';
import { Card, ConfirmDialog, Field, FormError } from '../components/ui';
import { usePortfolios } from '../PortfolioContext';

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

export default function PortfoliosPage() {
  // the portfolios are shared with the nav bar's drop-down, which refresh() brings up to date
  const { portfolios, error: loadError, refresh: load } = usePortfolios();
  const [form, setForm] = useState<FormState | null>(null);
  // the portfolio being moved, and the id of the parent chosen for it ('' = top level)
  const [moving, setMoving] = useState<{ portfolio: Portfolio; parentId: string } | null>(null);
  // moving the holdings in some securities to another portfolio: the destination ('' = not chosen yet), the securities
  // held (null while loading) and the ids of those ticked
  const [movingHoldings, setMovingHoldings] = useState<{
    portfolio: Portfolio; toId: string; securities: { id: number; name: string }[] | null; ticked: Set<number>;
  } | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState<number | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  // the row chosen in the tree, which the Add / Move / Edit / Delete buttons below it act on
  const [selectedId, setSelectedId] = useState<number | null>(null);

  const tree = useMemo(() => buildTree(portfolios ?? []), [portfolios]);

  // the top-level "All" portfolio is the one with no parent: it can have sub-portfolios added but nothing else
  const selected = selectedId === null ? undefined : findNode(selectedId)?.portfolio;
  const isRoot = selected?.parentId === null;

  // start with "All" selected; clear the selection if its portfolio goes away
  useEffect(() => {
    if (selectedId !== null && portfolios && !portfolios.some((p) => p.id === selectedId)) setSelectedId(null);
    if (selectedId === null && tree.length > 0) setSelectedId(tree[0].portfolio.id);
  }, [portfolios, tree, selectedId]);

  function findNode(id: number, nodes: TreeNode[] = tree): TreeNode | undefined {
    for (const n of nodes) {
      if (n.portfolio.id === id) return n;
      const found = findNode(id, n.children);
      if (found) return found;
    }
    return undefined;
  }

  async function openMoveHoldings(p: Portfolio) {
    setFormError(null);
    setMoving(null);
    setForm(null);
    setConfirmDelete(null);
    setMovingHoldings({ portfolio: p, toId: '', securities: null, ticked: new Set() });
    try {
      // with no date, every holding period is listed, so a security held in several periods appears several times
      const held = await api.listHoldings(p.id);
      const byId = new Map<number, string>();
      held.forEach((h) => byId.set(h.securityId, h.securityName));
      const securities = [...byId].map(([id, name]) => ({ id, name })).sort((a, b) => a.name.localeCompare(b.name));
      setMovingHoldings((cur) => (cur && cur.portfolio.id === p.id ? { ...cur, securities } : cur));
    } catch (err) {
      setMovingHoldings(null);
      setActionError(err instanceof Error ? err.message : 'Could not load the holdings.');
    }
  }

  async function onMoveHoldings(e: FormEvent) {
    e.preventDefault();
    if (!movingHoldings || movingHoldings.toId === '' || movingHoldings.ticked.size === 0) return;
    setSaving(true);
    setFormError(null);
    try {
      await api.moveHoldings(movingHoldings.portfolio.id, Number(movingHoldings.toId), [...movingHoldings.ticked]);
      setMovingHoldings(null);
      await load();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Could not move the holdings.');
    } finally {
      setSaving(false);
    }
  }

  function openAdd(parentId: number) {
    setFormError(null);
    setMoving(null);
    setMovingHoldings(null);
    setConfirmDelete(null);
    setForm({ editing: null, name: '', description: '', parentId: String(parentId), active: true });
  }

  function openMove(p: Portfolio) {
    setMovingHoldings(null);
    setFormError(null);
    setConfirmDelete(null);
    setForm(null);
    setMoving({ portfolio: p, parentId: p.parentId === null ? '' : String(p.parentId) });
  }

  function openEdit(p: Portfolio) {
    setFormError(null);
    setMoving(null);
    setMovingHoldings(null);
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
      parentId: Number(form.parentId),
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
        name: p.name, description: p.description, active: p.active, parentId: Number(parentId),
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
      if (movingHoldings?.portfolio.id === id) setMovingHoldings(null);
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
        // a portfolio with holdings cannot be a parent
        if (n.portfolio.holdingCount === 0) out.push({ id: n.portfolio.id, label: `${depth === 0 ? '' : `${'>'.repeat(depth)} `}${n.portfolio.name}` });
        walk(n.children, depth + 1);
      }
    };
    walk(tree, 0);
    return out;
  }

  /** The portfolios holdings can be moved to: active, with no sub-portfolios, and not the top-level "All". */
  function holdingDestinations(fromId: number) {
    const out: { id: number; label: string }[] = [];
    const walk = (nodes: TreeNode[], depth: number) => {
      for (const n of nodes) {
        const p = n.portfolio;
        if (!p.active) continue;   // nor anything inside it
        if (n.children.length === 0 && p.parentId !== null && p.id !== fromId) {
          out.push({ id: p.id, label: `${depth === 0 ? '' : `${'>'.repeat(depth)} `}${p.name}` });
        }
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
            <div className={`tree-row selectable${p.id === selectedId ? ' selected' : ''}`}
                 role="button" tabIndex={0} aria-pressed={p.id === selectedId}
                 onClick={() => setSelectedId(p.id)}
                 onKeyDown={(e) => { if (e.target === e.currentTarget && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); setSelectedId(p.id); } }}>
              <span className="tree-name">
                <strong>{p.name}</strong>
                {p.holdingCount > 0 && (
                  <span className="muted"> - <button type="button" className="link-btn" title="Move these holdings to another portfolio"
                                                    onClick={() => { setSelectedId(p.id); void openMoveHoldings(p); }}>
                    {p.holdingCount} {p.holdingCount === 1 ? 'holding' : 'holdings'}
                  </button></span>
                )}
                {p.description && <span className="muted"> — {p.description}</span>}
                {!p.active && <span className="badge">Inactive</span>}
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
    : `New Portfolio under ${parentName ?? ''}`;

  return (
    <Card title="Portfolios" subtitle="Select a portfolio, then use the buttons below to add a sub-portfolio, or to move, edit or delete it." wide>
      <FormError message={loadError} />
      <FormError message={actionError} />

      {portfolios && portfolios.length > 0 && renderNodes(tree)}

      {!form && !moving && !movingHoldings && (
        <div className="tree-buttons">
          <button className="btn" type="button" disabled={!selected || !selected.active || selected.holdingCount > 0}
                  title={selected && selected.holdingCount > 0 ? 'A portfolio with holdings cannot have sub-portfolios' : undefined} onClick={() => selected && openAdd(selected.id)}>Add</button>
          <button className="btn secondary" type="button" disabled={!selected || isRoot} onClick={() => selected && openMove(selected)}>Move</button>
          <button className="btn secondary" type="button" disabled={!selected || isRoot} onClick={() => selected && openEdit(selected)}>Edit</button>
          {/* a portfolio with sub-portfolios cannot be deleted until they are */}
          <button className="btn danger" type="button" disabled={!selected || isRoot || (findNode(selected.id)?.children.length ?? 0) > 0}
                  onClick={() => { if (selected) { setActionError(null); setConfirmDelete(selected.id); } }}>Delete</button>
        </div>
      )}

      {movingHoldings ? (
        <form onSubmit={onMoveHoldings} className="panel">
          <h2>Move holdings from {movingHoldings.portfolio.name}</h2>
          <label htmlFor="mh-to">Move to Portfolio</label>
          <select id="mh-to" value={movingHoldings.toId} autoFocus
                  onChange={(e) => setMovingHoldings({ ...movingHoldings, toId: e.target.value })}>
            <option value="">Choose a portfolio…</option>
            {holdingDestinations(movingHoldings.portfolio.id).map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
          </select>
          <fieldset className="check-list">
            <legend>Holdings</legend>
            {movingHoldings.securities === null && <p className="muted">Loading…</p>}
            {movingHoldings.securities?.map((s) => (
              <label key={s.id} className="check">
                <input type="checkbox" checked={movingHoldings.ticked.has(s.id)}
                       onChange={(e) => {
                         const ticked = new Set(movingHoldings.ticked);
                         if (e.target.checked) ticked.add(s.id); else ticked.delete(s.id);
                         setMovingHoldings({ ...movingHoldings, ticked });
                       }} />
                {s.name}
              </label>
            ))}
          </fieldset>
          <p className="muted">This sorts holdings into another portfolio; it is not a transfer, and no cash moves.</p>
          <FormError message={formError} />
          <button className="btn" type="submit"
                  disabled={saving || movingHoldings.toId === '' || movingHoldings.ticked.size === 0}>
            {saving ? 'Please wait…' : 'Move'}
          </button>
          <button className="btn secondary" type="button" onClick={() => setMovingHoldings(null)}>Cancel</button>
        </form>
      ) : moving ? (
        <form onSubmit={onMove} className="panel">
          <h2>Move {moving.portfolio.name}</h2>
          <label htmlFor="p-new-parent">New Parent Portfolio</label>
          <select id="p-new-parent" value={moving.parentId} autoFocus required
                  onChange={(e) => setMoving({ ...moving, parentId: e.target.value })}>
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
          {/* the parent is the row selected when Add was clicked, and changed with Move */}
          <label className="check">
            <input type="checkbox" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />
            Active
          </label>
          <FormError message={formError} />
          <button className="btn" type="submit" disabled={saving}>{saving ? 'Please wait…' : 'Save'}</button>
          <button className="btn secondary" type="button" onClick={() => setForm(null)}>Cancel</button>
        </form>
      ) : null}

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

      {!form && !moving && !movingHoldings && <Link className="btn secondary" to="/holdings">Back</Link>}
    </Card>
  );
}
