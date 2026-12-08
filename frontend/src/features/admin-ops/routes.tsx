import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const OperationsPage = lazy(() => import('./pages/OperationsPage'));
const OperationDetailPage = lazy(() => import('./pages/OperationDetailPage'));
const IntegrityPage = lazy(() => import('./pages/IntegrityPage'));
export const adminOpsRoutes: AppRoute[] = [
  {
    path: '/admin/operations',
    layout: 'admin',
    auth: 'admin',
    element: <OperationsPage />,
  },
  {
    path: '/admin/operations/projects/:projectId',
    layout: 'admin',
    auth: 'admin',
    element: <OperationDetailPage />,
  },
  {
    path: '/admin/integrity',
    layout: 'admin',
    auth: 'admin',
    element: <IntegrityPage />,
  },
];
