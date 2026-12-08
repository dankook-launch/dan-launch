import { Suspense, type ReactNode } from 'react';
import { createBrowserRouter, Navigate } from 'react-router';
import { RequireAuth } from '@/shared/auth/RequireAuth';
import { RequireAdmin } from '@/shared/auth/RequireAdmin';
import { GuestOnly } from '@/shared/auth/GuestOnly';
import { PublicLayout } from '@/shared/layout/PublicLayout';
import { ManageLayout } from '@/shared/layout/ManageLayout';
import { AdminLayout } from '@/shared/layout/AdminLayout';
import { Spinner, NotFound } from '@/shared/ui';
import type { AppRoute } from './routeTypes';
import { authRoutes } from '@/features/auth/routes';
import { teamRoutes } from '@/features/team/routes';
import { projectManageRoutes } from '@/features/project-manage/routes';
import { ProjectManageFrame } from '@/features/project-manage';
import { adminReviewRoutes } from '@/features/admin-review/routes';
import { exploreRoutes } from '@/features/explore/routes';
import { pledgeRoutes } from '@/features/pledge/routes';
import { myPledgesRoutes } from '@/features/my-pledges/routes';
import { benefitRoutes } from '@/features/benefit/routes';
import { walletRoutes } from '@/features/wallet/routes';
import { adminRevenueRoutes } from '@/features/admin-revenue/routes';
import { rewardsRoutes } from '@/features/rewards/routes';
import { settlementRoutes } from '@/features/settlement/routes';
import { adminOpsRoutes } from '@/features/admin-ops/routes';
export type { AppRoute } from './routeTypes';
const layouts = {
  public: PublicLayout,
  manage: ManageLayout,
  admin: AdminLayout,
};
function guard(auth: AppRoute['auth'], element: ReactNode) {
  switch (auth) {
    case 'user':
      return <RequireAuth>{element}</RequireAuth>;
    case 'admin':
      return <RequireAdmin>{element}</RequireAdmin>;
    case 'guest':
      return <GuestOnly>{element}</GuestOnly>;
    default:
      return element;
  }
}
const routes: AppRoute[] = [
  ...authRoutes,
  ...teamRoutes,
  ...projectManageRoutes,
  ...adminReviewRoutes,
  ...exploreRoutes,
  ...pledgeRoutes,
  ...myPledgesRoutes,
  ...benefitRoutes,
  ...walletRoutes,
  ...adminRevenueRoutes,
  ...rewardsRoutes.map((route) => ({
    ...route,
    element: <ProjectManageFrame>{route.element}</ProjectManageFrame>,
  })),
  ...settlementRoutes,
  ...adminOpsRoutes,
];
export const router = createBrowserRouter([
  { path: '/', element: <Navigate replace to="/projects" /> },
  ...routes.map(({ layout, auth, element, ...route }) => {
    const Layout = layouts[layout];
    return {
      ...route,
      element: (
        <Layout>
          <Suspense fallback={<Spinner />}>{guard(auth, element)}</Suspense>
        </Layout>
      ),
    };
  }),
  {
    path: '*',
    element: (
      <PublicLayout>
        <NotFound />
      </PublicLayout>
    ),
  },
]);
