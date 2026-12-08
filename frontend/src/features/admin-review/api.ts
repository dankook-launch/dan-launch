import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import type { ProjectFormData, Review } from '@/features/project-manage';
export interface PendingReview {
  projectId: number;
  round: number;
  projectName: string;
  teamName: string;
  requesterName: string;
  requestedAt: string;
}
export interface ReviewDetail {
  project: ProjectFormData & { status: string; teamName: string };
  benefits: {
    minAmount: number;
    name: string;
    description: string;
    capacity: number | null;
  }[];
  reviews: Review[];
  regFeePayer: { memberId: number; name: string } | null;
}
export const usePendingReviews = () =>
  useQuery({
    queryKey: ['adminReviews'],
    queryFn: async () =>
      (await api.get<PendingReview[]>('/admin/reviews')).data,
  });
export const useReviewDetail = (id: number) =>
  useQuery({
    queryKey: ['adminReviews', id],
    queryFn: async () =>
      (await api.get<ReviewDetail>(`/admin/reviews/${id}`)).data,
  });
export const decideReview = (
  id: number,
  decision: string,
  reason: string | null,
) => api.post(`/admin/reviews/${id}/decision`, { decision, reason });
