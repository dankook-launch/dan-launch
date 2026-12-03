import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const PledgeConfirmPage = lazy(() => import('./pages/PledgeConfirmPage'));
const PledgeResultPage = lazy(() => import('./pages/PledgeResultPage'));
export const pledgeRoutes: AppRoute[] = [
  {
    path: '/projects/:projectId/pledge',
    layout: 'public',
    auth: 'user',
    element: <PledgeConfirmPage />,
  },
  {
    path: '/pledges/:pledgeId/result',
    layout: 'public',
    auth: 'user',
    element: <PledgeResultPage />,
  },
];
