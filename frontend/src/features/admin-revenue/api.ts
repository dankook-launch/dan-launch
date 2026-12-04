import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import type { Page } from '@/shared/api/types';
export interface RevenueItem { transferId: number; type: string; amount: number; occurredAt: string; projectName: string | null }
export interface Revenue { from: string; to: string; regFee: number; regFeeRefund: number; successFee: number; net: number; platformBalance: number; allTimeNet: number; consistent: boolean; items: Page<RevenueItem> }
export interface RevenueFilter { from: string; to: string; type: string; page: number; size: number }
export function useRevenue(filter: RevenueFilter) {
  return useQuery({ queryKey: ['admin-revenue', filter], queryFn: async () => (await api.get<Revenue>('/admin/revenue', { params: { ...filter, type: filter.type || undefined } })).data });
}
