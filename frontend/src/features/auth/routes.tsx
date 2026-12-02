import type { AppRoute } from '@/app/routeTypes';
import { lazy } from 'react';
const Login = lazy(() => import('./pages/LoginPage'));
const Signup = lazy(() => import('./pages/SignupPage'));
export const authRoutes: AppRoute[] = [
  { path: '/login', layout: 'public', auth: 'guest', element: <Login /> },
  { path: '/signup', layout: 'public', auth: 'guest', element: <Signup /> },
];
