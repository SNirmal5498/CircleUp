import { Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './guards/ProtectedRoute';
import { AppLayout } from './layout/AppLayout';
import { DashboardPlaceholderPage } from './pages/DashboardPlaceholderPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { ProtectedWorkspacePlaceholderPage } from './pages/ProtectedWorkspacePlaceholderPage';
import { UnauthorizedPage } from './pages/UnauthorizedPage';

/**
 * Central route registry for Member Web.
 * Agents 2, 3, and 4 export pages from src/features/* and request route registration via Agent 1.
 */
export function AppRoutes() {
  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route path="/" element={<DashboardPlaceholderPage />} />
        <Route path="/unauthorized" element={<UnauthorizedPage />} />

        <Route element={<ProtectedRoute />}>
          <Route path="/workspace" element={<ProtectedWorkspacePlaceholderPage />} />
        </Route>

        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
