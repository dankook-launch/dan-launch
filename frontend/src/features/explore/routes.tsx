import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const exploreRoutes: AppRoute[] = [
  {
    path: '/projects',
    layout: 'public',
    auth: 'public',
    element: <ComingSoon />,
  },
  {
    path: '/projects/:projectId',
    layout: 'public',
    auth: 'public',
    element: <ComingSoon />,
  },
];
