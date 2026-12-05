import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const RewardsPage = lazy(() => import('./pages/RewardsPage'));
export const rewardsRoutes: AppRoute[] = [
  {
    path: '/manage/projects/:projectId/rewards',
    layout: 'manage',
    auth: 'user',
    element: <RewardsPage />,
  },
];
