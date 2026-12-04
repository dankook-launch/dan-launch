import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import type { Page } from '@/shared/api/types';
import { walletKeys } from '@/features/wallet';
export interface OperationProject {
  projectId: number;
  name: string;
  judgedAt: string | null;
  goalAmount: number;
  confirmedAmount: number | null;
  status: string;
}
export interface OperationRow extends OperationProject {
  refund: { pending: number; done: number; failed: number };
  settlementId: number | null;
  settlementStatus: string | null;
}
export interface RefundRow {
  refundId: number;
  memberName: string;
  amount: number;
  status: string;
  attemptCount: number;
  lastError: string | null;
  completedAt: string | null;
}
export interface OperationDetail {
  project: OperationProject;
  refunds: RefundRow[];
  settlement: {
    settlementId: number;
    grossAmount: number;
    feeAmount: number;
    netAmount: number;
    status: string;
    recipientName: string | null;
    lastError: string | null;
    paidAt: string | null;
  } | null;
  settlementItems: { paymentId: number; memberName: string; amount: number }[];
  settlementTransfers: {
    type: string;
    amount: number;
    occurredAt: string;
    toName: string;
  }[];
  jobs: {
    jobId: number;
    jobType: string;
    status: string;
    targetCount: number;
    completedCount: number;
    failedCount: number;
    startedAt: string;
    endedAt: string | null;
  }[];
}
export interface RetryResult {
  completed: number;
  failed: number;
}
export function useOperations(page: number) {
  return useQuery({
    queryKey: ['admin-operations', 'list', page],
    queryFn: async () =>
      (
        await api.get<Page<OperationRow>>('/admin/operations', {
          params: { page, size: 20 },
        })
      ).data,
  });
}
export function useOperationDetail(id: number) {
  return useQuery({
    queryKey: ['admin-operations', 'detail', id],
    enabled: Number.isSafeInteger(id) && id > 0,
    queryFn: async () =>
      (await api.get<OperationDetail>(`/admin/operations/projects/${id}`)).data,
  });
}
export function useRetryRefund(projectId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (target: number | 'all') =>
      (
        await api.post<RetryResult>(
          target === 'all'
            ? `/admin/operations/projects/${projectId}/refunds/retry`
            : `/admin/refunds/${target}/retry`,
        )
      ).data,
    onSuccess: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: ['admin-operations'] }),
        client.invalidateQueries({ queryKey: walletKeys.all }),
      ]);
    },
  });
}

export interface SettlementRetryResult {
  status: string;
  lastError: string | null;
}
export interface IntegrityCheck {
  code: string;
  title: string;
  ok: boolean;
  violations: Record<string, unknown>[];
}
export function useRetrySettlement() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) =>
      (await api.post<SettlementRetryResult>(`/admin/settlements/${id}/retry`))
        .data,
    onSuccess: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: ['admin-operations'] }),
        client.invalidateQueries({ queryKey: ['admin-integrity'] }),
        client.invalidateQueries({ queryKey: ['admin-revenue'] }),
        client.invalidateQueries({ queryKey: walletKeys.all }),
      ]);
    },
  });
}
export function useIntegrity() {
  return useQuery({
    queryKey: ['admin-integrity'],
    queryFn: async () =>
      (await api.get<IntegrityCheck[]>('/admin/integrity')).data,
  });
}
