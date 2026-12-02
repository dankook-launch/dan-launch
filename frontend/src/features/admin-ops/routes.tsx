import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const adminOpsRoutes: AppRoute[] = [
  {
    path: '/admin/operations',
    layout: 'admin',
    auth: 'admin',
    element: <ComingSoon />,
  },
  {
    path: '/admin/operations/projects/:projectId',
    layout: 'admin',
    auth: 'admin',
    element: <ComingSoon />,
  },
  {
    path: '/admin/integrity',
    layout: 'admin',
    auth: 'admin',
    element: <ComingSoon />,
  },
];
