import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import { ApiErrorException } from '@/shared/api/types';
export interface Me {
  memberId: number;
  email: string;
  name: string;
  department: string | null;
  role: 'USER' | 'ADMIN';
}
export const meKey = ['auth', 'me'] as const;
export async function fetchMe(): Promise<Me | null> {
  try {
    return (await api.get<Me>('/auth/me')).data;
  } catch (error) {
    if (error instanceof ApiErrorException && error.status === 401) return null;
    throw error;
  }
}
export function useMe() {
  return useQuery({
    queryKey: meKey,
    queryFn: fetchMe,
    staleTime: 5 * 60 * 1000,
  });
}
