import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const WalletPage = lazy(() => import('./pages/WalletPage'));
export const walletRoutes: AppRoute[] = [
  {
    path: '/me/wallet',
    layout: 'public',
    auth: 'user',
    element: <WalletPage />,
  },
];
