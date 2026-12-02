import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const myPledgesRoutes: AppRoute[] = [
  {
    path: '/me/pledges',
    layout: 'public',
    auth: 'user',
    element: <ComingSoon />,
  },
];
