import { BrowserRouter } from 'react-router-dom';
import { AuthProvider } from './providers/AuthProvider';
import { AppRoutes } from './routes';

export function App() {
  return (
    <BrowserRouter>
      <AuthProvider bootstrapSession>
        <AppRoutes />
      </AuthProvider>
    </BrowserRouter>
  );
}
