import type { ReactNode } from 'react';
import { NavLink, useParams } from 'react-router';
import { PublicLayout } from './PublicLayout';
export function ManageLayout({ children }: { children: ReactNode }) {
  const { teamId, projectId } = useParams();
  return (
    <PublicLayout>
      <div className="grid gap-8 md:grid-cols-[210px_1fr]">
        <aside className="flex flex-col gap-4 rounded-xl border border-line bg-white p-5 text-sm [&_a.active]:font-bold [&_a.active]:text-brand-700">
          <p className="text-xs font-semibold tracking-wide text-muted">
            프로젝트 관리
          </p>
          <NavLink to="/teams">내 팀 목록</NavLink>
          {teamId && (
            <NavLink to={`/teams/${teamId}/projects`}>팀 프로젝트</NavLink>
          )}
          {projectId && (
            <>
              <NavLink to={`/manage/projects/${projectId}`}>기본 정보</NavLink>
              <NavLink to={`/manage/projects/${projectId}/rewards`}>
                리워드 지급
              </NavLink>
              <NavLink to={`/manage/projects/${projectId}/settlement`}>
                정산·출시
              </NavLink>
            </>
          )}
        </aside>
        <div className="min-w-0">{children}</div>
      </div>
    </PublicLayout>
  );
}
