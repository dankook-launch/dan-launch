import {
  useQuery,
  keepPreviousData,
  type QueryClient,
} from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import type { Preview } from '@/features/explore';

// B.4 응답 형식 그대로

export interface PledgePreview extends Preview {
  open: boolean;
  balance: number;
  expectedBalance: number;
  insufficient: boolean;
}

export interface GrantedBenefit {
  minAmount: number;
  name: string;
}

export interface PledgeResult {
  pledgeId: number;
  projectId: number;
  projectName: string;
  amount: number;
  deducted: number;
  balanceAfter: number;
  pledgedAt: string;
  grantedBenefits: GrantedBenefit[];
  replay: boolean;
}

export interface PledgeRequest {
  amount: number;
  expectedMinAmounts: number[];
}

export const pledgeKeys = {
  preview: (projectId: number) => ['pledge', 'preview', projectId] as const,
  previewOf: (projectId: number, amount: number) =>
    ['pledge', 'preview', projectId, amount] as const,
  result: (pledgeId: number) => ['pledge', 'result', pledgeId] as const,
};

export async function fetchPledgePreview(projectId: number, amount: number) {
  return (
    await api.get<PledgePreview>(`/projects/${projectId}/pledge-preview`, {
      params: { amount },
    })
  ).data;
}

/** 후원 확정. 요청 키는 화면이 들고 있다가 재시도 때 같은 값을 보낸다 (공통 7.5). */
export async function createPledge(
  projectId: number,
  body: PledgeRequest,
  requestKey: string,
) {
  return (
    await api.post<PledgeResult>(`/projects/${projectId}/pledges`, body, {
      headers: { 'Idempotency-Key': requestKey },
    })
  ).data;
}

export async function fetchPledgeResult(pledgeId: number) {
  return (await api.get<PledgeResult>(`/pledges/${pledgeId}`)).data;
}

export function usePledgePreview(projectId: number, amount: number) {
  return useQuery({
    queryKey: pledgeKeys.previewOf(projectId, amount),
    queryFn: () => fetchPledgePreview(projectId, amount),
    enabled: Number.isFinite(projectId) && amount >= 1000,
    placeholderData: keepPreviousData,
  });
}

export function usePledgeResult(pledgeId: number) {
  return useQuery({
    queryKey: pledgeKeys.result(pledgeId),
    queryFn: () => fetchPledgeResult(pledgeId),
    enabled: Number.isFinite(pledgeId),
  });
}

/** 공통 9.6: 후원 확정·취소 후 무효화할 키 */
export async function invalidateAfterPledge(
  client: QueryClient,
  projectId?: number,
) {
  await Promise.all([
    client.invalidateQueries({ queryKey: ['wallet'] }),
    client.invalidateQueries({ queryKey: ['explore'] }),
    client.invalidateQueries({ queryKey: ['myPledges'] }),
    projectId === undefined
      ? client.invalidateQueries({ queryKey: ['pledge', 'preview'] })
      : client.invalidateQueries({ queryKey: pledgeKeys.preview(projectId) }),
  ]);
}
