import { useQuery, keepPreviousData } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import type { Page } from '@/shared/api/types';

// B.4 응답 형식 그대로 (백엔드 PledgeViews 와 1:1)

export type Category = 'DIGITAL' | 'PERFORMANCE' | 'PUBLICATION' | 'EVENT';
export type BenefitPolicy = 'CUMULATIVE' | 'SINGLE';

export interface BenefitView {
  minAmount: number;
  maxAmount: number | null; // null = 이상
  name: string;
  description: string;
  capacity: number | null; // null = 무제한
  remaining: number | null;
  soldOut: boolean;
}

export interface PreviewBenefit extends BenefitView {
  eligible: boolean;
  target: boolean;
}

export interface Preview {
  amount: number;
  policy: BenefitPolicy;
  cheerOnly: boolean;
  targetMinAmounts: number[];
  benefits: PreviewBenefit[];
}

export interface ProjectCard {
  projectId: number;
  name: string;
  tagline: string;
  category: Category;
  imageUrl: string;
  progressStage: string;
  teamName: string;
  goalAmount: number;
  raisedAmount: number;
  percent: number;
  endAt: string;
}

export interface ProjectPublic {
  projectId: number;
  name: string;
  tagline: string;
  category: Category;
  imageUrl: string;
  videoUrl: string;
  demoUrl: string | null;
  problemDescription: string;
  progressStage: string;
  teamName: string;
  status: string;
  goalAmount: number;
  raisedAmount: number;
  percent: number;
  supporterCount: number;
  startAt: string;
  endAt: string;
  releaseDueDate: string;
  releasedAt: string | null;
  releaseUrl: string | null;
  benefitPolicy: BenefitPolicy;
  benefits: BenefitView[];
  canPledge: boolean;
  isTeamMember: boolean;
}

export const exploreKeys = {
  all: ['explore'] as const,
  list: (category: Category | null, page: number) =>
    ['explore', 'list', { category, page }] as const,
  detail: (projectId: number) => ['explore', 'detail', projectId] as const,
  preview: (projectId: number, amount: number) =>
    ['explore', 'preview', projectId, amount] as const,
};

export const PAGE_SIZE = 12;

export async function fetchProjects(category: Category | null, page: number) {
  return (
    await api.get<Page<ProjectCard>>('/projects', {
      params: { category: category ?? undefined, page, size: PAGE_SIZE },
    })
  ).data;
}

export async function fetchProject(projectId: number) {
  return (await api.get<ProjectPublic>(`/projects/${projectId}`)).data;
}

export async function fetchBenefitPreview(projectId: number, amount: number) {
  return (
    await api.get<Preview>(`/projects/${projectId}/benefit-preview`, {
      params: { amount },
    })
  ).data;
}

export function useProjects(category: Category | null, page: number) {
  return useQuery({
    queryKey: exploreKeys.list(category, page),
    queryFn: () => fetchProjects(category, page),
    placeholderData: keepPreviousData,
  });
}

export function useProject(projectId: number) {
  return useQuery({
    queryKey: exploreKeys.detail(projectId),
    queryFn: () => fetchProject(projectId),
    enabled: Number.isFinite(projectId),
  });
}

export function useBenefitPreview(
  projectId: number,
  amount: number,
  enabled: boolean,
) {
  return useQuery({
    queryKey: exploreKeys.preview(projectId, amount),
    queryFn: () => fetchBenefitPreview(projectId, amount),
    enabled: enabled && Number.isFinite(projectId) && amount >= 0,
    placeholderData: keepPreviousData,
  });
}

/** 금액 구간 표시: "3,000원 ~ 9,999원" / "20,000원 이상" */
export function amountRange(b: Pick<BenefitView, 'minAmount' | 'maxAmount'>) {
  const min = `${b.minAmount.toLocaleString('ko-KR')}원`;
  return b.maxAmount == null
    ? `${min} 이상`
    : `${min} ~ ${b.maxAmount.toLocaleString('ko-KR')}원`;
}

/** 남은 자리 표시: "남은 9/10" / "무제한" / "마감" */
export function seatLabel(
  b: Pick<BenefitView, 'capacity' | 'remaining' | 'soldOut'>,
) {
  if (b.capacity == null) return '무제한';
  if (b.soldOut) return '마감';
  return `남은 ${b.remaining}/${b.capacity}`;
}
