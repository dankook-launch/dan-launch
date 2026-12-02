import { QueryClient, QueryObserver } from '@tanstack/react-query';
import { expect, it } from 'vitest';
import { resetSession } from './resetSession';
import { meKey, type Me } from './useMe';

it('notifies mounted guards on logout and discards the previous member cache', async () => {
  const client = new QueryClient();
  const me: Me = {
    memberId: 1,
    email: 'a@example.test',
    name: 'A',
    department: null,
    role: 'ADMIN',
  };
  client.setQueryData(meKey, me);
  client.setQueryData(['wallet', 'me'], { balance: 1000 });
  const observer = new QueryObserver<Me | null>(client, {
    queryKey: meKey,
    enabled: false,
  });
  const changes: (Me | null | undefined)[] = [];
  const unsubscribe = observer.subscribe((result) => changes.push(result.data));
  await resetSession(client, null);
  expect(changes.at(-1)).toBeNull();
  expect(observer.getCurrentResult().data).toBeNull();
  expect(client.getQueryData(['wallet', 'me'])).toBeUndefined();
  unsubscribe();
  client.clear();
});
