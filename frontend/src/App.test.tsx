import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import App from './App';
import recommendationsFixture from './test/fixtures/recommendations.json';

function renderAt(path: string) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, refetchOnWindowFocus: false },
      mutations: { retry: false },
    },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('application acceptance', () => {
  const routes: [string, string][] = [
    ['/overview', 'FinOps overview'],
    ['/explorer', 'Cost explorer'],
    ['/trends', 'Cost trends'],
    ['/recommendations', 'Recommendations'],
    ['/resources', 'Resource efficiency'],
    ['/inventory', 'Resource inventory'],
    ['/kubernetes', 'Kubernetes efficiency'],
    ['/governance', 'Budgets & anomalies'],
    ['/pricing', 'Pricing models'],
  ];

  it.each(routes)('renders the %s route', async (path, heading) => {
    renderAt(path);

    expect(await screen.findByRole('heading', { level: 1, name: heading })).toBeInTheDocument();
    expect((await screen.findAllByText('Synthetic dataset')).length).toBeGreaterThan(0);
    expect(screen.getByText('ecom-platform')).toBeInTheDocument();
  });

  it('drills from a service footprint into resource details', async () => {
    renderAt('/inventory');
    await screen.findByRole('heading', { level: 1, name: 'Resource inventory' });

    await userEvent.click(await screen.findByTestId('footprint-service-Compute Engine'));

    expect(await screen.findByText('Compute Engine details')).toBeInTheDocument();
    expect(await screen.findByText('checkout-api-01')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('Name wildcard e.g. checkout-*')).toBeInTheDocument();

    await userEvent.click(screen.getByText('checkout-api-01'));
    expect((await screen.findAllByText('machine-family=n2-standard')).length).toBeGreaterThan(0);
  });

  it('redirects the root route to the overview', async () => {
    renderAt('/');

    expect(await screen.findByRole('heading', { level: 1, name: 'FinOps overview' })).toBeInTheDocument();
  });

  it('shows live KPIs and a working CSV export link', async () => {
    renderAt('/overview');

    await screen.findByRole('heading', { level: 1, name: 'FinOps overview' });
    expect((await screen.findAllByText('Net spend')).length).toBeGreaterThan(0);
    expect((await screen.findAllByText('€99,465')).length).toBeGreaterThan(0);

    const exportLink = screen.getByRole('link', { name: /Export CSV/i });
    expect(exportLink).toHaveAttribute('href');
    expect(exportLink.getAttribute('href')).toContain('/costs/export.csv');
    expect(exportLink.getAttribute('href')).toContain('from=2026-10-30');
  });

  it('navigates between pages through the shell', async () => {
    renderAt('/overview');
    await screen.findByRole('heading', { level: 1, name: 'FinOps overview' });

    await userEvent.click(screen.getByRole('link', { name: 'Cost explorer' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Cost explorer' })).toBeInTheDocument();
  });

  it('opens a recommendation and accepts it', async () => {
    const recommendation = recommendationsFixture.items[0];
    renderAt('/recommendations');
    await screen.findByRole('heading', { level: 1, name: 'Recommendations' });

    await userEvent.click((await screen.findAllByText(recommendation.title))[0]);
    await userEvent.click(screen.getByRole('button', { name: 'Accept' }));

    expect(await screen.findByText('Status: accepted')).toBeInTheDocument();
  });

  it('renders budget and anomaly content on the governance page', async () => {
    renderAt('/governance');

    await screen.findByRole('heading', { level: 1, name: 'Budgets & anomalies' });
    expect((await screen.findAllByText(/Commerce Core Platform/)).length).toBeGreaterThan(0);
  });

  it('renders pricing rates for the primary region', async () => {
    renderAt('/pricing');

    await screen.findByRole('heading', { level: 1, name: 'Pricing models' });
    expect((await screen.findAllByText(/Compute Engine/)).length).toBeGreaterThan(0);
  });
});
