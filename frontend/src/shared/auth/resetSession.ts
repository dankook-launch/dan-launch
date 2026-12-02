import type { QueryClient } from '@tanstack/react-query';
import { meKey, type Me } from './useMe';

export async function resetSession(client: QueryClient, me: Me | null) {
  await client.cancelQueries();
  // Preserve the observed me query so mounted guards and the header update immediately.
  client.setQueryData(meKey, me);
  client.removeQueries({
    predicate: (query) =>
      !(query.queryKey[0] === meKey[0] && query.queryKey[1] === meKey[1]),
  });
}
