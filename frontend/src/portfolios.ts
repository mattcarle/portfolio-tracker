import type { Portfolio } from './api';

/** A portfolio, how deep it sits in the hierarchy, and its name with those of its ancestors ("Parent - Child"). */
export interface Entry {
  portfolio: Portfolio;
  depth: number;
  path: string;
}

/** The portfolios depth first, by name within each parent (a portfolio whose parent is missing counts as top level). */
export function hierarchy(portfolios: Portfolio[]) {
  const ids = new Set(portfolios.map((p) => p.id));
  const childrenOf = new Map<number, Portfolio[]>();
  for (const p of [...portfolios].sort((a, b) => a.name.localeCompare(b.name))) {
    const key = p.parentId !== null && ids.has(p.parentId) ? p.parentId : 0;
    childrenOf.set(key, [...(childrenOf.get(key) ?? []), p]);
  }
  const entries: Entry[] = [];
  const walk = (parentId: number, depth: number, parentPath: string) => {
    for (const p of childrenOf.get(parentId) ?? []) {
      const path = parentPath ? `${parentPath} - ${p.name}` : p.name;
      entries.push({ portfolio: p, depth, path });
      walk(p.id, depth + 1, path);
    }
  };
  walk(0, 0, '');
  return { entries, childrenOf };
}

/** Ids of the portfolios that hold securities (those with no sub-portfolios) at or beneath this one. */
export function leafIdsUnder(id: number, childrenOf: Map<number, Portfolio[]>): number[] {
  const kids = childrenOf.get(id);
  return kids ? kids.flatMap((k) => leafIdsUnder(k.id, childrenOf)) : [id];
}

/** The option text for a portfolio in a drop-down: its name after those of its parents, e.g. "Pensions - SIPP". */
export function portfolioLabel({ portfolio, path }: Entry): string {
  return `${path}${portfolio.active ? '' : ' (inactive)'}`;
}

const SELECTED_KEY = 'selectedPortfolioId';

/** The portfolio last chosen on the Portfolios or Transactions page, remembered in the browser. */
export function getSelectedPortfolioId(): number | null {
  const saved = Number(localStorage.getItem(SELECTED_KEY));
  return saved > 0 ? saved : null;
}

export function setSelectedPortfolioId(id: number): void {
  localStorage.setItem(SELECTED_KEY, String(id));
}
