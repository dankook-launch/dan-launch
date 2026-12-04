import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const MyPledgesPage = lazy(() => import('./pages/MyPledgesPage'));
export const myPledgesRoutes: AppRoute[] = [
  {
    path: '/me/pledges',
    layout: 'public',
    auth: 'user',
    element: <MyPledgesPage />,
  },
];
