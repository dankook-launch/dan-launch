import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import { useMe } from '@/shared/auth/useMe';
import type { Page } from '@/shared/api/types';
export interface Wallet { walletId: number; balance: number }
export interface ChargeResult { paymentId: number; amount: number; balance: number; chargedAt: string; replay: boolean }
export const walletKeys = { all: ['wallet'] as const, me: ['wallet', 'me'] as const };
export async function fetchWallet() { return (await api.get<Wallet>('/me/wallet')).data; }
export function useWallet() {
  const me = useMe();
  return useQuery({ queryKey: walletKeys.me, queryFn: fetchWallet, enabled: !!me.data });
}
export async function chargeWallet(amount: number, key: string) {
  return (await api.post<ChargeResult>('/me/wallet/charges', { amount }, { headers: { 'Idempotency-Key': key } })).data;
}
export interface Transfer { transferId: number; type: string; occurredAt: string; delta: number; balanceAfter: number; projectName: string | null }
export interface TransferFilter { type: string; from: string; to: string; page: number; size: number }
export function useTransfers(filter: TransferFilter) {
  return useQuery({ queryKey: ['wallet', 'transfers', filter], queryFn: async () => (await api.get<Page<Transfer>>('/me/wallet/transfers', { params: { ...filter, type: filter.type || undefined } })).data });
}
