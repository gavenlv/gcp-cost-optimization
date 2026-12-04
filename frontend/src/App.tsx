import { Navigate, Route, Routes } from 'react-router-dom';
import { AlertTriangle, BarChart3 } from 'lucide-react';
import { useMeta } from './lib/api';
import { FilterProvider } from './lib/filters';
import { AppShell } from './components/AppShell';
import { Spinner } from './components/ui';
import OverviewPage from './pages/OverviewPage';
import ExplorerPage from './pages/ExplorerPage';
import TrendsPage from './pages/TrendsPage';
import RecommendationsPage from './pages/RecommendationsPage';
import ResourcesPage from './pages/ResourcesPage';
import InventoryPage from './pages/InventoryPage';
import KubernetesPage from './pages/KubernetesPage';
import GovernancePage from './pages/GovernancePage';
import PricingPage from './pages/PricingPage';

export default function App() {
  const meta = useMeta();

  if (meta.isLoading) {
    return (
      <div className="grid min-h-screen place-items-center bg-canvas">
        <div className="flex flex-col items-center gap-3">
          <span className="grid h-11 w-11 place-items-center rounded-xl bg-gradient-to-br from-blue-500 to-cyan-500 text-white shadow-lg">
            <BarChart3 className="h-5 w-5" />
          </span>
          <div className="text-[13px] font-semibold text-ink">FinOps control plane</div>
          <div className="flex items-center gap-2 text-[11.5px] text-muted">
            <Spinner /> Connecting to the billing export…
          </div>
        </div>
      </div>
    );
  }

  if (meta.isError || !meta.data) {
    return (
      <div className="grid min-h-screen place-items-center bg-canvas px-6">
        <div className="panel max-w-md p-6 text-center">
          <span className="mx-auto grid h-10 w-10 place-items-center rounded-full bg-rose-50 text-rose-600">
            <AlertTriangle className="h-5 w-5" />
          </span>
          <h1 className="mt-3 text-[15px] font-semibold text-ink">Billing data is unavailable</h1>
          <p className="mt-1 text-[12px] text-muted">
            The API could not be reached. Start the backend on port 8080 and reload this page.
          </p>
          <button
            type="button"
            onClick={() => window.location.reload()}
            className="mt-4 inline-flex h-8 items-center rounded-lg bg-ink px-3 text-[12px] font-medium text-white hover:bg-slate-800"
          >
            Retry connection
          </button>
        </div>
      </div>
    );
  }

  return (
    <FilterProvider meta={meta.data}>
      <AppShell>
        <Routes>
          <Route path="/" element={<Navigate to="/overview" replace />} />
          <Route path="/overview" element={<OverviewPage />} />
          <Route path="/explorer" element={<ExplorerPage />} />
          <Route path="/trends" element={<TrendsPage />} />
          <Route path="/recommendations" element={<RecommendationsPage />} />
          <Route path="/resources" element={<ResourcesPage />} />
          <Route path="/inventory" element={<InventoryPage />} />
          <Route path="/kubernetes" element={<KubernetesPage />} />
          <Route path="/governance" element={<GovernancePage />} />
          <Route path="/pricing" element={<PricingPage />} />
          <Route path="*" element={<Navigate to="/overview" replace />} />
        </Routes>
      </AppShell>
    </FilterProvider>
  );
}
