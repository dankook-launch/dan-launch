import type { ReactNode } from 'react';
import { useParams } from 'react-router';
import { ErrorBox, NotFound, Spinner } from '@/shared/ui';
import { useProjectManage } from './api';
import { ProjectManageHeader } from './ProjectManageHeader';

/** App-level composition keeps D's rewards feature independent of A internals. */
export function ProjectManageFrame({ children }: { children: ReactNode }) {
  const id = Number(useParams().projectId);
  const project = useProjectManage(id);
  if (!Number.isSafeInteger(id) || id <= 0) return <NotFound />;
  if (project.isPending) return <Spinner />;
  if (project.isError)
    return (
      <ErrorBox error={project.error} onRetry={() => void project.refetch()} />
    );
  return (
    <div className="space-y-6">
      <ProjectManageHeader project={project.data} />
      {children}
    </div>
  );
}
