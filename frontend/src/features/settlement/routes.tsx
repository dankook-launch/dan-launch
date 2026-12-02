import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const settlementRoutes: AppRoute[] = [
  {
    path: '/manage/projects/:projectId/settlement',
    layout: 'manage',
    auth: 'user',
    element: <ComingSoon />,
  },
];
