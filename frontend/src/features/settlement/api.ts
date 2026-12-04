import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';

export interface SettlementView {
  projectId: number;
  status: string;
  goalAmount: number;
  confirmedAmount: number | null;
  judgedAt: string | null;
  isLeader: boolean;
  releasedAt: string | null;
  releaseUrl: string | null;
  settlement: {
    settlementId: number;
    grossAmount: number;
    feeRate: number;
    feeAmount: number;
    netAmount: number;
    status: string;
    paidAt: string | null;
    recipientName: string | null;
    lastError: string | null;
  } | null;
  refundProgress: {
    total: number;
    done: number;
    pending: number;
    failed: number;
  } | null;
  jobs: {
    jobType: string;
    status: string;
    startedAt: string;
    endedAt: string | null;
  }[];
}

export function useSettlement(projectId: number) {
  return useQuery({
    queryKey: ['settlement', projectId],
    enabled: Number.isSafeInteger(projectId) && projectId > 0,
    queryFn: async () =>
      (
        await api.get<SettlementView>(
          `/manage/projects/${projectId}/settlement`,
        )
      ).data,
  });
}
