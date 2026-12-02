import { QueryClient, QueryCache, MutationCache } from '@tanstack/react-query';
import { ApiErrorException } from '@/shared/api/types';
import { resetSession } from '@/shared/auth/resetSession';
async function handleError(error: unknown) {
  if (error instanceof ApiErrorException && error.status === 401) {
    await resetSession(queryClient, null);
    if (!['/login', '/signup'].includes(window.location.pathname))
      window.location.assign(
        `/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`,
      );
  }
}
export const queryClient = new QueryClient({
  queryCache: new QueryCache({ onError: handleError }),
  mutationCache: new MutationCache({ onError: handleError }),
  defaultOptions: {
    queries: {
      retry: (count, error) =>
        !(
          error instanceof ApiErrorException &&
          [401, 403, 404, 409].includes(error.status)
        ) && count < 1,
    },
    mutations: { retry: false },
  },
});
