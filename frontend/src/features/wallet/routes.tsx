import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ComingSoon = lazy(() => import('@/shared/ui/ComingSoon'));
export const walletRoutes: AppRoute[] = [
  {
    path: '/me/wallet',
    layout: 'public',
    auth: 'user',
    element: <ComingSoon />,
  },
];
