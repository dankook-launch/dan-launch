import type { ReactNode } from 'react';
import { useMe } from './useMe';
import { Spinner, ErrorBox, NotFound } from '@/shared/ui';
export function RequireAdmin({ children }: { children: ReactNode }) {
  const me = useMe();
  if (me.isPending) return <Spinner />;
  if (me.error) return <ErrorBox error={me.error} />;
  return me.data?.role === 'ADMIN' ? children : <NotFound />;
}
