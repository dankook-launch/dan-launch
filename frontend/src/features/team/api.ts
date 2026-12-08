import { useQuery } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
export interface TeamSummary {
  teamId: number;
  name: string;
  myRole: string;
  activeMemberCount: number;
  projectCount: number;
}
export interface TeamMember {
  memberId: number;
  name: string;
  email: string;
  role: string;
  status: string;
  joinedAt: string;
  leftAt: string | null;
}
export interface TeamDetail {
  teamId: number;
  name: string;
  description: string | null;
  createdOn: string;
  myRole: string;
  members: TeamMember[];
}
export const teamKeys = {
  all: ['teams'] as const,
  detail: (id: number) => ['teams', id] as const,
};
export const useTeams = () =>
  useQuery({
    queryKey: teamKeys.all,
    queryFn: async () => (await api.get<TeamSummary[]>('/teams')).data,
  });
export const useTeam = (id: number) =>
  useQuery({
    queryKey: teamKeys.detail(id),
    queryFn: async () => (await api.get<TeamDetail>(`/teams/${id}`)).data,
  });
export const createTeam = async (form: { name: string; description: string }) =>
  (await api.post<{ teamId: number }>('/teams', form)).data;
export const addMember = (id: number, email: string) =>
  api.post(`/teams/${id}/members`, { email });
export const removeMember = (id: number, member: number) =>
  api.post(`/teams/${id}/members/${member}/remove`);
export const delegateLeader = (id: number, memberId: number) =>
  api.post(`/teams/${id}/leader`, { memberId });
export const leaveTeam = (id: number) => api.post(`/teams/${id}/leave`);
