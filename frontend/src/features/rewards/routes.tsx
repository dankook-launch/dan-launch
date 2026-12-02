import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const rewardsRoutes: AppRoute[] = [
  {
    path: '/manage/projects/:projectId/rewards',
    layout: 'manage',
    auth: 'user',
    element: <ComingSoon />,
  },
];
