import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { useMe } from './useMe';
import { Spinner, ErrorBox } from '@/shared/ui';
export function RequireAuth({ children }: { children: ReactNode }) {
  const me = useMe();
  const location = useLocation();
  if (me.isPending) return <Spinner />;
  if (me.error)
    return <ErrorBox error={me.error} onRetry={() => void me.refetch()} />;
  return me.data ? (
    children
  ) : (
    <Navigate
      replace
      to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`}
    />
  );
}
