import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const RevenuePage = lazy(() => import('./pages/RevenuePage'));
export const adminRevenueRoutes: AppRoute[] = [
  {
    path: '/admin/revenue',
    layout: 'admin',
    auth: 'admin',
    element: <RevenuePage />,
  },
];
