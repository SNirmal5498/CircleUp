import { BrowserRouter } from 'react-router-dom';
import { AdminAuthProvider } from './providers/AdminAuthProvider';
import { AdminRoutes } from './routes';

export function App() {
  return (
    <BrowserRouter>
      <AdminAuthProvider bootstrapSession>
        <AdminRoutes />
      </AdminAuthProvider>
    </BrowserRouter>
  );
}
