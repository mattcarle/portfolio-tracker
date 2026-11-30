import type { Portfolio } from './api';

/** Names of a portfolio and its ancestors, e.g. "Pensions / SIPP". */
export function pathName(p: Portfolio, all: Portfolio[]): string {
  const names = [p.name];
  for (let cur: Portfolio | undefined = p; cur?.parentId != null; ) {
    cur = all.find((x) => x.id === cur!.parentId);
    if (cur) names.unshift(cur.name);
  }
  return names.join(' / ');
}
