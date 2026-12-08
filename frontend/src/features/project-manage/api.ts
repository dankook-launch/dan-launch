import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
export interface ProjectFormData {
  name: string;
  tagline: string;
  category: string;
  imageUrl: string;
  videoUrl: string;
  demoUrl: string | null;
  problemDescription: string;
  progressStage: string;
  goalAmount: number;
  startAt: string;
  endAt: string;
  releaseDueDate: string;
  benefitPolicy: string;
}
export interface ProjectManage {
  projectId: number;
  teamId: number;
  teamName: string;
  myRole: string;
  status: string;
  form: ProjectFormData;
  editableFields: string[];
  benefitCount: number;
  regFeePaid: boolean;
  regFeeAmount: number;
  canRequestReview: boolean;
  confirmedAmount: number | null;
  judgedAt: string | null;
  releasedAt: string | null;
  releaseUrl: string | null;
}
export interface ProjectSummary {
  projectId: number;
  name: string;
  category: string;
  status: string;
  goalAmount: number;
  startAt: string;
  endAt: string;
}
export interface Review {
  round: number;
  requestedByName: string;
  requestedAt: string;
  reviewerName: string | null;
  decision: string | null;
  reason: string | null;
  decidedAt: string | null;
}
export interface Notice {
  noticeId: number;
  title: string;
  body: string;
  createdAt: string;
  authorName: string;
}
export const projectKey = (id: number) => ['projectManage', id] as const;
export const useProjectManage = (id: number) =>
  useQuery({
    queryKey: projectKey(id),
    enabled: Number.isSafeInteger(id) && id > 0,
    queryFn: async () =>
      (await api.get<ProjectManage>(`/manage/projects/${id}`)).data,
  });
export const useTeamProjects = (team: number) =>
  useQuery({
    queryKey: ['teamProjects', team],
    queryFn: async () =>
      (await api.get<ProjectSummary[]>(`/teams/${team}/projects`)).data,
  });
export const createProject = async (team: number, form: ProjectFormData) =>
  (await api.post<{ projectId: number }>(`/teams/${team}/projects`, form)).data;
export const updateProject = async (id: number, form: ProjectFormData) =>
  (await api.put<ProjectManage>(`/manage/projects/${id}`, form)).data;
export const requestReview = async (id: number) =>
  (
    await api.post<{ round: number; regFeeCharged: boolean }>(
      `/manage/projects/${id}/review-request`,
    )
  ).data;
export const useReviews = (id: number) =>
  useQuery({
    queryKey: ['projectReviews', id],
    queryFn: async () =>
      (await api.get<Review[]>(`/manage/projects/${id}/reviews`)).data,
  });
export const useNotices = (id: number) =>
  useQuery({
    queryKey: ['projectNotices', id],
    queryFn: async () =>
      (await api.get<Notice[]>(`/projects/${id}/notices`)).data,
  });
export const createNotice = (
  id: number,
  form: { title: string; body: string },
) => api.post(`/manage/projects/${id}/notices`, form);
export const releaseProject = async (id: number, releaseUrl: string | null) =>
  (
    await api.post<{ status: string; releasedAt: string }>(
      `/manage/projects/${id}/release`,
      { releaseUrl },
    )
  ).data;
export function useReleaseMutation(id: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (url: string | null) => releaseProject(id, url),
    onSuccess: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: projectKey(id) }),
        client.invalidateQueries({ queryKey: ['settlement', id] }),
        client.invalidateQueries({ queryKey: ['teamProjects'] }),
      ]);
    },
  });
}
