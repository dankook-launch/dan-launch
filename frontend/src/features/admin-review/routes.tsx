import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const adminReviewRoutes: AppRoute[] = [
  {
    path: '/admin/reviews',
    layout: 'admin',
    auth: 'admin',
    element: <ComingSoon />,
  },
  {
    path: '/admin/reviews/:projectId',
    layout: 'admin',
    auth: 'admin',
    element: <ComingSoon />,
  },
];
