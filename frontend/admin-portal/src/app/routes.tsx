import { Route, Routes } from 'react-router-dom';
import { AdminProtectedRoute } from './guards/AdminProtectedRoute';
import { AdminLayout } from './layout/AdminLayout';
import { AdminDashboardPlaceholderPage } from './pages/AdminDashboardPlaceholderPage';
import { AdminNotFoundPage } from './pages/AdminNotFoundPage';
import { AdminProtectedConsolePage } from './pages/AdminProtectedConsolePage';
import { AdminUnauthorizedPage } from './pages/AdminUnauthorizedPage';

/**
 * Central route registry for Admin Portal.
 * Agents 3 (rules) and 4 (reports) export pages from src/features/* and request registration via Agent 1.
 */
export function AdminRoutes() {
  return (
    <Routes>
      <Route element={<AdminLayout />}>
        <Route path="/" element={<AdminDashboardPlaceholderPage />} />
        <Route path="/unauthorized" element={<AdminUnauthorizedPage />} />

        <Route element={<AdminProtectedRoute />}>
          <Route path="/console" element={<AdminProtectedConsolePage />} />
        </Route>

        <Route path="*" element={<AdminNotFoundPage />} />
      </Route>
    </Routes>
  );
}
