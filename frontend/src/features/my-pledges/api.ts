import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';

// B.4 MyPledge 형식 그대로

export interface MyPledgeBenefit {
  minAmount: number;
  name: string;
  grantStatus: 'GRANTED' | 'CANCELED';
  deliveryStatus: 'SENT' | 'DIRECT_DONE' | 'FAILED' | null;
  method: 'EMAIL' | 'DIRECT' | null;
  codeUrl: string | null;
}

export interface MyPledge {
  pledgeId: number;
  projectId: number;
  projectName: string;
  imageUrl: string;
  projectStatus: string;
  amount: number;
  status: 'PAID' | 'CANCELED' | 'REFUNDED';
  pledgedAt: string;
  canceledAt: string | null;
  cancelable: boolean;
  refund: {
    status: 'PENDING' | 'DONE' | 'FAILED';
    reason: string;
    completedAt: string | null;
  } | null;
  benefits: MyPledgeBenefit[];
}

export interface CancelResult {
  pledgeId: number;
  refundId: number;
  refundedAmount: number;
  replay: boolean;
}

export const myPledgesKeys = { all: ['myPledges'] as const };

export function useMyPledges() {
  return useQuery({
    queryKey: myPledgesKeys.all,
    queryFn: async () => (await api.get<MyPledge[]>('/me/pledges')).data,
  });
}

export async function cancelPledge(pledgeId: number, requestKey: string) {
  return (
    await api.post<CancelResult>(`/me/pledges/${pledgeId}/cancel`, null, {
      headers: { 'Idempotency-Key': requestKey },
    })
  ).data;
}
