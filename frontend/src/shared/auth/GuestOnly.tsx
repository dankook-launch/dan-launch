import type { ReactNode } from 'react';
import { Navigate, useSearchParams } from 'react-router';
import { safeNext } from './safeNext';
import { useMe } from './useMe';
import { Spinner, ErrorBox } from '@/shared/ui';
export function GuestOnly({ children }: { children: ReactNode }) {
  const me = useMe();
  const [params] = useSearchParams();
  if (me.isPending) return <Spinner />;
  if (me.error)
    return <ErrorBox error={me.error} onRetry={() => void me.refetch()} />;
  return me.data ? (
    <Navigate replace to={safeNext(params.get('next'))} />
  ) : (
    children
  );
}
