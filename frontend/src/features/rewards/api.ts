import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import { ApiErrorException } from '@/shared/api/types';

export type RewardFilter =
  'ALL' | 'UNDELIVERED' | 'SENT' | 'FAILED' | 'DIRECT_DONE';
export interface RewardGroup {
  minAmount: number;
  name: string;
  total: number;
  undelivered: number;
}
export interface RewardGroups {
  rewardEnabled: boolean;
  groups: RewardGroup[];
}
export interface RewardRow {
  pledgeId: number;
  name: string;
  email: string;
  amount: number;
  pledgedAt: string;
  minAmount: number;
  deliveryId: number | null;
  method: 'EMAIL' | 'DIRECT' | null;
  deliveryStatus: 'SENT' | 'FAILED' | 'DIRECT_DONE' | null;
  codeUrl: string | null;
  memo: string | null;
  deliveredAt: string | null;
  attempts: number;
}
export type RewardCommand =
  | {
      type: 'create';
      pledgeId: number;
      minAmount: number;
      method: 'EMAIL' | 'DIRECT';
      codeUrl: string | null;
      memo: string | null;
    }
  | {
      type: 'edit';
      deliveryId: number;
      codeUrl: string | null;
      memo: string | null;
      resend: boolean;
    }
  | { type: 'resend'; deliveryId: number }
  | { type: 'direct'; minAmount: number; pledgeIds: number[] };
export interface BulkDirectResult {
  done: number;
  skipped: number;
}
const root = (id: number) => `/manage/projects/${id}/rewards`;

export function useRewardGroups(projectId: number) {
  return useQuery({
    queryKey: ['rewards', projectId, 'groups'],
    enabled: Number.isSafeInteger(projectId) && projectId > 0,
    queryFn: async () =>
      (await api.get<RewardGroups>(`${root(projectId)}/groups`)).data,
  });
}
export function useRewardRows(
  projectId: number,
  minAmount: number,
  filter: RewardFilter,
) {
  return useQuery({
    queryKey: ['rewards', projectId, 'rows', minAmount, filter],
    queryFn: async () =>
      (
        await api.get<RewardRow[]>(root(projectId), {
          params: { minAmount, filter },
        })
      ).data,
  });
}
export function useRewardAction(projectId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (
      command: RewardCommand,
    ): Promise<RewardRow | BulkDirectResult> => {
      switch (command.type) {
        case 'create': {
          const { pledgeId, minAmount, method, codeUrl, memo } = command;
          return (
            await api.post<RewardRow>(root(projectId), {
              pledgeId,
              minAmount,
              method,
              codeUrl,
              memo,
            })
          ).data;
        }
        case 'edit':
          return (
            await api.put<RewardRow>(
              `${root(projectId)}/${command.deliveryId}`,
              {
                codeUrl: command.codeUrl,
                memo: command.memo,
                resend: command.resend,
              },
            )
          ).data;
        case 'resend':
          return (
            await api.post<RewardRow>(
              `${root(projectId)}/${command.deliveryId}/resend`,
            )
          ).data;
        case 'direct':
          return (
            await api.post<BulkDirectResult>(`${root(projectId)}/bulk-direct`, {
              minAmount: command.minAmount,
              pledgeIds: command.pledgeIds,
            })
          ).data;
      }
    },
    // Also refresh after 403/409 or an ambiguous network error; never blindly replay a write.
    onSettled: () =>
      client.invalidateQueries({ queryKey: ['rewards', projectId] }),
  });
}

export async function downloadRewards(projectId: number, minAmount: number) {
  try {
    const response = await api.get<Blob>(
      `/manage/projects/${projectId}/rewards.csv`,
      {
        params: { minAmount },
        responseType: 'blob',
      },
    );
    if (!response.data.type.startsWith('text/csv'))
      throw new Error('CSV 파일을 받지 못했습니다. 다시 시도해 주세요.');
    const url = URL.createObjectURL(response.data);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `rewards_${projectId}_${minAmount}.csv`;
    document.body.append(anchor);
    anchor.click();
    anchor.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (error) {
    // The shared interceptor cannot decode a JSON error received as a Blob.
    if (error instanceof ApiErrorException) {
      const message =
        error.status === 403
          ? 'CSV를 내려받을 권한이 없습니다.'
          : error.status === 404
            ? '프로젝트를 찾을 수 없습니다.'
            : 'CSV를 내려받지 못했습니다. 잠시 후 다시 시도해 주세요.';
      throw new ApiErrorException(error.status, error.code, message);
    }
    throw error;
  }
}
