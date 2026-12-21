import { useEffect, useRef, useState } from 'react';
import type { Portfolio } from '../api';

/** A holding that can be ticked: key is "portfolioId:securityId". */
export interface HoldingChoice {
  key: string;
  portfolioId: number;
  portfolioName: string;
  securityName: string;
}

/** A checkbox that can show a mixed state (some of what is under it is ticked). */
function TriCheckbox({ checked, mixed, onChange, label }: { checked: boolean; mixed: boolean; onChange: (ticked: boolean) => void; label: string }) {
  const ref = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (ref.current) ref.current.indeterminate = mixed;
  }, [mixed]);
  return (
    <label className="check">
      <input ref={ref} type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
      {label}
    </label>
  );
}

/**
 * The holdings to include in a graph as a tree: the portfolio at the root, then its sub-portfolios, and finally the holdings.
 * Ticking a portfolio ticks everything under it; a section with children can be collapsed.
 */
export default function HoldingFilterTree({ root, childrenOf, choices, excluded, onTick }: {
  root: Portfolio;
  childrenOf: Map<number, Portfolio[]>;
  choices: HoldingChoice[];
  excluded: Set<string>;
  /** ticks or unticks the holdings with the given keys */
  onTick: (keys: string[], ticked: boolean) => void;
}) {
  // a portfolio with sub-portfolios starts open and one with only holdings starts closed; this holds those the user flipped
  const [flipped, setFlipped] = useState<Set<number>>(new Set());
  const toggle = (id: number) => setFlipped((prev) => {
    const next = new Set(prev);
    if (next.has(id)) next.delete(id); else next.add(id);
    return next;
  });

  const byPortfolio = new Map<number, HoldingChoice[]>();
  for (const c of choices) byPortfolio.set(c.portfolioId, [...(byPortfolio.get(c.portfolioId) ?? []), c]);

  // every portfolio of the tree, so that holdings in any other (an inactive sub-portfolio) are not lost
  const inTree = new Set<number>();
  const collect = (p: Portfolio) => { inTree.add(p.id); (childrenOf.get(p.id) ?? []).forEach(collect); };
  collect(root);
  const strays = choices.filter((c) => !inTree.has(c.portfolioId));

  /** the holdings at or under a portfolio */
  function under(p: Portfolio): HoldingChoice[] {
    return [...(byPortfolio.get(p.id) ?? []), ...(childrenOf.get(p.id) ?? []).flatMap(under)];
  }

  function node(p: Portfolio, depth: number) {
    const kids = childrenOf.get(p.id) ?? [];
    const own = byPortfolio.get(p.id) ?? [];
    const all = under(p);
    if (all.length === 0 && p.id !== root.id) return null;   // nothing to choose in it
    const ticked = all.filter((c) => !excluded.has(c.key)).length;
    const hasChildren = kids.length > 0 || own.length > 0;
    const open = (kids.length > 0) !== flipped.has(p.id);
    return (
      <li key={p.id} role="treeitem" aria-expanded={hasChildren ? open : undefined}>
        <div className="ft-row" style={{ paddingLeft: depth * 14 }}>
          {hasChildren ? (
            <button type="button" className="ft-toggle" aria-label={`${open ? 'Collapse' : 'Expand'} ${p.name}`} onClick={() => toggle(p.id)}>
              {open ? '▾' : '▸'}
            </button>
          ) : <span className="ft-toggle" />}
          <TriCheckbox label={p.name} checked={all.length > 0 && ticked === all.length} mixed={ticked > 0 && ticked < all.length}
                       onChange={(on) => onTick(all.map((c) => c.key), on)} />
        </div>
        {open && (
          <ul role="group">
            {kids.map((k) => node(k, depth + 1))}
            {own.map((c) => (
              <li key={c.key} role="treeitem">
                <div className="ft-row" style={{ paddingLeft: (depth + 1) * 14 }}>
                  <span className="ft-toggle" />
                  <TriCheckbox label={c.securityName} checked={!excluded.has(c.key)} mixed={false} onChange={(on) => onTick([c.key], on)} />
                </div>
              </li>
            ))}
          </ul>
        )}
      </li>
    );
  }

  return (
    <ul role="tree" className="filter-tree">
      {node(root, 0)}
      {strays.map((c) => (
        <li key={c.key} role="treeitem">
          <div className="ft-row">
            <span className="ft-toggle" />
            <TriCheckbox label={`${c.portfolioName}: ${c.securityName}`} checked={!excluded.has(c.key)} mixed={false}
                         onChange={(on) => onTick([c.key], on)} />
          </div>
        </li>
      ))}
    </ul>
  );
}
