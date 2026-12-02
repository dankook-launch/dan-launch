import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const teamRoutes: AppRoute[] = [
  { path: '/teams', layout: 'manage', auth: 'user', element: <ComingSoon /> },
  {
    path: '/teams/:teamId',
    layout: 'manage',
    auth: 'user',
    element: <ComingSoon />,
  },
];
