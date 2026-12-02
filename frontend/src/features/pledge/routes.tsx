import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const pledgeRoutes: AppRoute[] = [
  {
    path: '/projects/:projectId/pledge',
    layout: 'public',
    auth: 'user',
    element: <ComingSoon />,
  },
  {
    path: '/pledges/:pledgeId/result',
    layout: 'public',
    auth: 'user',
    element: <ComingSoon />,
  },
];
