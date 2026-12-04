import { http, HttpResponse } from 'msw';
import meta from './fixtures/meta.json';
import overview from './fixtures/overview.json';
import series from './fixtures/series.json';
import table from './fixtures/table.json';
import records from './fixtures/records.json';
import recommendations from './fixtures/recommendations.json';
import resources from './fixtures/resources.json';
import footprint from './fixtures/footprint.json';
import footprintDetails from './fixtures/footprint-details.json';
import anomalies from './fixtures/anomalies.json';
import budgets from './fixtures/budgets.json';
import pricing from './fixtures/pricing.json';
import dataSource from './fixtures/data-source.json';
import gkeOverview from './fixtures/gke-overview.json';
import gkePods from './fixtures/gke-pods.json';
import gkeNodes from './fixtures/gke-nodes.json';
import gkeStatus from './fixtures/gke-status.json';

export const API = 'http://localhost/api';

export const handlers = [
  http.get(`${API}/meta`, () => HttpResponse.json(meta)),
  http.get(`${API}/overview`, () => HttpResponse.json(overview)),
  http.get(`${API}/costs/series`, () => HttpResponse.json(series)),
  http.get(`${API}/costs/table`, () => HttpResponse.json(table)),
  http.get(`${API}/costs/records`, () => HttpResponse.json(records)),
  http.get(`${API}/recommendations`, () => HttpResponse.json(recommendations)),
  http.patch(`${API}/recommendations/:id`, async ({ params, request }) => {
    const body = (await request.json()) as { status: string };
    return HttpResponse.json({ ...recommendations.items[0], id: String(params.id), status: body.status });
  }),
  http.get(`${API}/resources`, () => HttpResponse.json(resources)),
  http.get(`${API}/resources/footprint`, () => HttpResponse.json(footprint)),
  http.get(`${API}/resources/footprint/details`, () => HttpResponse.json(footprintDetails)),
  http.get(`${API}/anomalies`, () => HttpResponse.json(anomalies)),
  http.get(`${API}/budgets`, () => HttpResponse.json(budgets)),
  http.get(`${API}/pricing`, () => HttpResponse.json(pricing)),
  http.get(`${API}/data-source`, () => HttpResponse.json(dataSource)),
  http.post(`${API}/data-source/refresh`, () => HttpResponse.json(dataSource)),
  http.get(`${API}/gke/overview`, () => HttpResponse.json(gkeOverview)),
  http.get(`${API}/gke/pods`, () => HttpResponse.json(gkePods)),
  http.get(`${API}/gke/nodes`, () => HttpResponse.json(gkeNodes)),
  http.get(`${API}/gke/status`, () => HttpResponse.json(gkeStatus)),
  http.post(`${API}/gke/refresh`, () => HttpResponse.json(gkeStatus)),
];
