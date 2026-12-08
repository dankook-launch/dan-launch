import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const List = lazy(() =>
    import('./ReviewPages').then((m) => ({ default: m.ReviewListPage })),
  ),
  Detail = lazy(() =>
    import('./ReviewPages').then((m) => ({ default: m.ReviewDetailPage })),
  );
export const adminReviewRoutes: AppRoute[] = [
  { path: '/admin/reviews', layout: 'admin', auth: 'admin', element: <List /> },
  {
    path: '/admin/reviews/:projectId',
    layout: 'admin',
    auth: 'admin',
    element: <Detail />,
  },
];
