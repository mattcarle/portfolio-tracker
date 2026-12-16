import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, type Portfolio } from './api';
import { activePortfolios, getSelectedPortfolioId, hierarchy, setSelectedPortfolioId, type Entry } from './portfolios';

interface PortfolioState {
  /** all the user's portfolios, inactive ones too; null until loaded */
  portfolios: Portfolio[] | null;
  error: string | null;
  /** the portfolios in use (active, and not inside an inactive one) depth first, with how deep each sits, and the sub-portfolios of each (key 0 = top level) */
  entries: Entry[];
  childrenOf: Map<number, Portfolio[]>;
  /** the portfolio chosen in the nav bar (the first one until a choice is made); null if there are none */
  selected: Portfolio | null;
  select: (id: number) => void;
  /** reloads the portfolios, after they have been changed */
  refresh: () => Promise<void>;
}

const PortfolioContext = createContext<PortfolioState | undefined>(undefined);

/** Holds the user's portfolios and the one chosen in the nav bar, so that the choice carries over between pages. */
export function PortfolioProvider({ children }: { children: ReactNode }) {
  const [portfolios, setPortfolios] = useState<Portfolio[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(getSelectedPortfolioId);

  const refresh = useCallback(async () => {
    try {
      setPortfolios(await api.listPortfolios());
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not load portfolios.');
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const { entries, childrenOf } = useMemo(() => hierarchy(activePortfolios(portfolios ?? [])), [portfolios]);
  const selected = entries.find((e) => e.portfolio.id === selectedId)?.portfolio ?? entries.find((e) => e.depth > 0)?.portfolio ?? entries[0]?.portfolio ?? null;

  const select = useCallback((id: number) => {
    setSelectedId(id);
    setSelectedPortfolioId(id);
  }, []);

  const value = useMemo(
    () => ({ portfolios, error, entries, childrenOf, selected, select, refresh }),
    [portfolios, error, entries, childrenOf, selected, select, refresh],
  );
  return <PortfolioContext.Provider value={value}>{children}</PortfolioContext.Provider>;
}

export function usePortfolios(): PortfolioState {
  const ctx = useContext(PortfolioContext);
  if (!ctx) throw new Error('usePortfolios must be used inside PortfolioProvider');
  return ctx;
}
