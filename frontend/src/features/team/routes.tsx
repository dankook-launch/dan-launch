import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const TeamsPage = lazy(() =>
  import('./TeamPages').then((m) => ({ default: m.TeamsPage })),
);
const TeamPage = lazy(() =>
  import('./TeamPages').then((m) => ({ default: m.TeamPage })),
);
export const teamRoutes: AppRoute[] = [
  { path: '/teams', layout: 'manage', auth: 'user', element: <TeamsPage /> },
  {
    path: '/teams/:teamId',
    layout: 'manage',
    auth: 'user',
    element: <TeamPage />,
  },
];
