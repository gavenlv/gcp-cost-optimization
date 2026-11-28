import { describe, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { buildParams, exportUrl, refreshDataSource, updateRecommendation } from './api';
import type { FilterState } from './types';
import { server } from '../test/server';
import { API } from '../test/handlers';

const filter: FilterState = {
  from: '2026-11-01',
  to: '2026-11-28',
  projects: ['ecom-prod-core', 'ecom-dr'],
  envs: ['production'],
  q: '  checkout  ',
};

describe('api helpers', () => {
  it('builds repeated filter parameters', () => {
    const params = buildParams(filter);

    expect(params.get('from')).toBe('2026-11-01');
    expect(params.get('to')).toBe('2026-11-28');
    expect(params.getAll('project')).toEqual(['ecom-prod-core', 'ecom-dr']);
    expect(params.getAll('env')).toEqual(['production']);
    expect(params.get('q')).toBe('checkout');
  });

  it('omits blank search terms', () => {
    const params = buildParams({ ...filter, q: '   ' });
    expect(params.has('q')).toBe(false);
  });

  it('merges extra parameters and skips empty values', () => {
    const params = buildParams(filter, {
      dimension: 'service',
      limit: 25,
      flag: true,
      empty: '',
      missing: undefined,
      nothing: null,
      names: ['a', '', 'b'],
    });

    expect(params.get('dimension')).toBe('service');
    expect(params.get('limit')).toBe('25');
    expect(params.get('flag')).toBe('true');
    expect(params.has('empty')).toBe(false);
    expect(params.has('missing')).toBe(false);
    expect(params.has('nothing')).toBe(false);
    expect(params.getAll('names')).toEqual(['a', 'b']);
  });

  it('builds a download URL from the same filter', () => {
    const url = exportUrl(filter);

    expect(url).toContain(`${API}/costs/export.csv?from=2026-11-01&to=2026-11-28`);
    expect(url).toContain('project=ecom-prod-core');
    expect(url).toContain('env=production');
    expect(url).toContain('q=checkout');
  });

  it('refreshes the data source', async () => {
    const status = await refreshDataSource();
    expect(status.source).toBe('synthetic');
    expect(status.enabled).toBe(false);
  });

  it('updates a recommendation status', async () => {
    const updated = await updateRecommendation('rec-test', 'accepted');
    expect(updated.id).toBe('rec-test');
    expect(updated.status).toBe('accepted');
  });

  it('surfaces refresh failures', async () => {
    server.use(http.post(`${API}/data-source/refresh`, () => new HttpResponse(null, { status: 500 })));

    await expect(refreshDataSource()).rejects.toThrow('Could not refresh billing data (500)');
  });

  it('surfaces recommendation update failures', async () => {
    server.use(http.patch(`${API}/recommendations/:id`, () => new HttpResponse(null, { status: 422 })));

    await expect(updateRecommendation('rec-test', 'accepted')).rejects.toThrow(
      'Could not update recommendation (422)',
    );
  });
});
