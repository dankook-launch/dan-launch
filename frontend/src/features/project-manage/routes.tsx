import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const projectManageRoutes: AppRoute[] = [
  {
    path: '/teams/:teamId/projects',
    layout: 'manage',
    auth: 'user',
    element: <ComingSoon />,
  },
  {
    path: '/teams/:teamId/projects/new',
    layout: 'manage',
    auth: 'user',
    element: <ComingSoon />,
  },
  {
    path: '/manage/projects/:projectId',
    layout: 'manage',
    auth: 'user',
    element: <ComingSoon />,
  },
];
