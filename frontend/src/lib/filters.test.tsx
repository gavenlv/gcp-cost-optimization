import type { ReactNode } from 'react';
import { describe, expect, it } from 'vitest';
import { act, renderHook } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { FilterProvider, useFilters } from './filters';
import type { Meta } from './types';
import metaFixture from '../test/fixtures/meta.json';

const meta = metaFixture as Meta;

function wrapper({ children }: { children: ReactNode }) {
  return (
    <MemoryRouter initialEntries={['/overview']}>
      <FilterProvider meta={meta}>{children}</FilterProvider>
    </MemoryRouter>
  );
}

describe('filters context', () => {
  it('derives the default trailing thirty day range', () => {
    const { result } = renderHook(() => useFilters(), { wrapper });

    expect(result.current.filter.from).toBe('2026-10-30');
    expect(result.current.filter.to).toBe('2026-11-28');
    expect(result.current.filter.projects).toEqual([]);
    expect(result.current.filter.envs).toEqual([]);
    expect(result.current.filter.q).toBe('');
  });

  it('updates ranges, projects, environments and search terms', () => {
    const { result } = renderHook(() => useFilters(), { wrapper });

    act(() => result.current.setRange('2026-11-01', '2026-11-15'));
    expect(result.current.filter.from).toBe('2026-11-01');
    expect(result.current.filter.to).toBe('2026-11-15');

    act(() => result.current.setProjects(['ecom-prod-core', 'ecom-dr']));
    expect(result.current.filter.projects).toEqual(['ecom-prod-core', 'ecom-dr']);

    act(() => result.current.setEnvs(['production']));
    expect(result.current.filter.envs).toEqual(['production']);

    act(() => result.current.setSearch('checkout'));
    expect(result.current.filter.q).toBe('checkout');

    act(() => result.current.setSearch('   '));
    expect(result.current.filter.q).toBe('');
  });

  it('resets back to the default range', () => {
    const { result } = renderHook(() => useFilters(), { wrapper });

    act(() => result.current.setProjects(['ecom-dr']));
    act(() => result.current.reset());

    expect(result.current.filter.projects).toEqual([]);
    expect(result.current.filter.from).toBe('2026-10-30');
    expect(result.current.filter.to).toBe('2026-11-28');
  });

  it('guards against use outside the provider', () => {
    expect(() => renderHook(() => useFilters())).toThrow('useFilters must be used inside FilterProvider');
  });
});
