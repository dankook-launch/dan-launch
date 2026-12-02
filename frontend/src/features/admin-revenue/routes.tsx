import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const adminRevenueRoutes: AppRoute[] = [
  {
    path: '/admin/revenue',
    layout: 'admin',
    auth: 'admin',
    element: <ComingSoon />,
  },
];
