import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const ExplorePage = lazy(() => import('./pages/ExplorePage'));
const ProjectDetailPage = lazy(() => import('./pages/ProjectDetailPage'));
export const exploreRoutes: AppRoute[] = [
  {
    path: '/projects',
    layout: 'public',
    auth: 'public',
    element: <ExplorePage />,
  },
  {
    path: '/projects/:projectId',
    layout: 'public',
    auth: 'public',
    element: <ProjectDetailPage />,
  },
];
