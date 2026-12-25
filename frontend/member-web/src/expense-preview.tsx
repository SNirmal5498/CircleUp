import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import { AuthProvider } from './app/providers/AuthProvider';
import { ExpensesPage } from './features/expenses/pages/ExpensesPage';
import './shared/styles/global.css';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider initialStatus="unauthenticated">
        <ExpensesPage
          groupId="11111111-1111-1111-1111-111111111111"
        />
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
);
