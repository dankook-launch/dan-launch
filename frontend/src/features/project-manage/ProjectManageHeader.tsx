import { Link } from 'react-router';
import { StatusBadge } from '@/shared/ui';
import type { ProjectManage } from './api';
export function ProjectManageHeader({ project }: { project: ProjectManage }) {
  const messages: Record<string, string> = {
    DRAFT: '내용과 혜택을 작성한 뒤 대표가 심사를 요청할 수 있습니다.',
    IN_REVIEW: '심사 중에는 수정할 수 없습니다.',
    APPROVED: '모집 시작 시각에 자동으로 공개 모집이 시작됩니다.',
    ONGOING: '모집 중에는 소개 내용만 수정할 수 있습니다.',
    SUCCEEDED:
      '출시 예정일을 조정하거나 정산·출시 화면에서 출시를 등록할 수 있습니다.',
    REJECTED: '반려된 프로젝트입니다. 등록비는 원납부자에게 반환됩니다.',
    FAILED: '목표 미달 프로젝트입니다. 정산 화면에서 환불 진행을 확인하세요.',
    RELEASED: '출시·공개가 완료되었습니다.',
  };
  return (
    <header className="space-y-3">
      <Link className="text-brand-700" to={`/teams/${project.teamId}/projects`}>
        {project.teamName} · 팀 프로젝트
      </Link>
      <div className="flex flex-wrap items-center gap-3">
        <h1>{project.form.name}</h1>
        <StatusBadge group="projectStatus" code={project.status} />
      </div>
      <p className="text-muted">{messages[project.status]}</p>
    </header>
  );
}
