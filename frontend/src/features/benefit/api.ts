import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';

// B.4 GET·PUT /api/manage/projects/{projectId}/benefits

export interface ManagedBenefit {
  minAmount: number;
  name: string;
  description: string;
  capacity: number | null;
  remaining: number | null;
}

export interface ManagedBenefits {
  policy: 'CUMULATIVE' | 'SINGLE';
  editable: boolean;
  benefits: ManagedBenefit[];
}

export interface BenefitInput {
  minAmount: number;
  name: string;
  description: string;
  capacity: number | null;
}

export const benefitKeys = {
  manage: (projectId: number) => ['benefit', 'manage', projectId] as const,
};

export function useManagedBenefits(projectId: number) {
  return useQuery({
    queryKey: benefitKeys.manage(projectId),
    queryFn: async () =>
      (await api.get<ManagedBenefits>(`/manage/projects/${projectId}/benefits`))
        .data,
  });
}

export async function saveBenefits(
  projectId: number,
  benefits: BenefitInput[],
) {
  return (
    await api.put<ManagedBenefits>(`/manage/projects/${projectId}/benefits`, {
      benefits,
    })
  ).data;
}
