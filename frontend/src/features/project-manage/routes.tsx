import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const List = lazy(() =>
    import('./ProjectPages').then((m) => ({ default: m.TeamProjectsPage })),
  ),
  New = lazy(() =>
    import('./ProjectPages').then((m) => ({ default: m.NewProjectPage })),
  ),
  Edit = lazy(() =>
    import('./ProjectPages').then((m) => ({ default: m.ProjectPage })),
  );
export const projectManageRoutes: AppRoute[] = [
  {
    path: '/teams/:teamId/projects',
    layout: 'manage',
    auth: 'user',
    element: <List />,
  },
  {
    path: '/teams/:teamId/projects/new',
    layout: 'manage',
    auth: 'user',
    element: <New />,
  },
  {
    path: '/manage/projects/:projectId',
    layout: 'manage',
    auth: 'user',
    element: <Edit />,
  },
];
