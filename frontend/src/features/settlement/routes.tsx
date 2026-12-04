import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const SettlementPage = lazy(() => import('./pages/SettlementPage'));
export const settlementRoutes: AppRoute[] = [
  {
    path: '/manage/projects/:projectId/settlement',
    layout: 'manage',
    auth: 'user',
    element: <SettlementPage />,
  },
];
