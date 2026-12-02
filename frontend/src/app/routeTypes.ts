import type { RouteObject } from 'react-router';
export type AppRoute = RouteObject & {
  layout: 'public' | 'manage' | 'admin';
  auth: 'public' | 'guest' | 'user' | 'admin';
};
