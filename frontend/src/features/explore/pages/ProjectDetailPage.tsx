import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { useQuery } from '@tanstack/react-query';
import { ExternalLink, PlayCircle } from 'lucide-react';
import { api } from '@/shared/api/client';
import { date, label } from '@/shared/lib/format';
import {
  Badge,
  Card,
  DateTime,
  EmptyState,
  ErrorBox,
  Money,
  ProgressBar,
  Remaining,
  Spinner,
  StatusBadge,
  Tabs,
} from '@/shared/ui';
import { amountRange, seatLabel, useProject, type ProjectPublic } from '../api';
import { PledgeBox } from '../components/PledgeBox';

/** A-12 공개 소식 (A 의 API, 응답 형식은 A.4) */
interface Notice {
  noticeId: number;
  title: string;
  body: string;
  createdAt: string;
  authorName: string;
}

function Notices({ projectId }: { projectId: number }) {
  const { data, isPending, error, refetch } = useQuery({
    queryKey: ['explore', 'notices', projectId],
    queryFn: async () =>
      (await api.get<Notice[]>(`/projects/${projectId}/notices`)).data,
  });
  if (isPending) return <Spinner />;
  if (error) return <ErrorBox error={error} onRetry={() => refetch()} />;
  if (data.length === 0) return <EmptyState title="아직 소식이 없습니다" />;
  return (
    <ul className="space-y-4">
      {data.map((n) => (
        <li key={n.noticeId} className="rounded-xl border border-line p-4">
          <p className="font-semibold">{n.title}</p>
          <p className="mt-1 text-xs text-muted">
            {n.authorName} · <DateTime value={n.createdAt} />
          </p>
          <p className="mt-3 whitespace-pre-wrap">{n.body}</p>
        </li>
      ))}
    </ul>
  );
}

function BenefitTable({ project }: { project: ProjectPublic }) {
  if (project.benefits.length === 0)
    return <EmptyState title="등록된 혜택 그룹이 없습니다" />;
  return (
    <div className="space-y-3">
      <p className="text-sm text-muted">
        지급 방식: <b>{label('policy', project.benefitPolicy)}</b>{' '}
        {project.benefitPolicy === 'CUMULATIVE'
          ? '— 자격이 되는 혜택 그룹을 모두 받습니다.'
          : '— 자격이 되는 그룹 중 가장 높은 1개를 받습니다.'}
      </p>
      <table className="w-full text-left text-sm">
        <thead className="border-b border-line text-muted">
          <tr>
            <th className="py-2">혜택</th>
            <th>금액 구간</th>
            <th className="text-right">남은 자리</th>
          </tr>
        </thead>
        <tbody>
          {project.benefits.map((b) => (
            <tr key={b.minAmount} className="border-b border-line align-top">
              <td className="py-3">
                <p className="font-semibold">{b.name}</p>
                <p className="whitespace-pre-wrap text-muted">
                  {b.description}
                </p>
              </td>
              <td className="py-3">{amountRange(b)}</td>
              <td className="py-3 text-right">
                {b.soldOut ? (
                  <Badge className="bg-red-50 text-danger">마감</Badge>
                ) : (
                  seatLabel(b)
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function SideCard({ project }: { project: ProjectPublic }) {
  const judged = ['SUCCEEDED', 'FAILED', 'RELEASED'].includes(project.status);
  return (
    <Card className="sticky top-20 space-y-4">
      <StatusBadge group="projectStatus" code={project.status} />
      <div>
        <p className="text-sm text-muted">
          {judged ? '확정 금액' : '모인 금액'}
        </p>
        <p className="text-3xl font-bold">
          <Money value={project.raisedAmount} />
        </p>
        <p className="text-sm text-muted">
          목표 <Money value={project.goalAmount} />
        </p>
      </div>
      <ProgressBar percent={project.percent} />
      <dl className="grid grid-cols-2 gap-y-2 text-sm">
        <dt className="text-muted">후원자</dt>
        <dd className="text-right">{project.supporterCount}명</dd>
        <dt className="text-muted">마감</dt>
        <dd className="text-right">
          <DateTime value={project.endAt} />
          <br />
          <span className="text-brand-700">
            <Remaining end={project.endAt} />
          </span>
        </dd>
        <dt className="text-muted">출시·공개 예정</dt>
        <dd className="text-right">{date(project.releaseDueDate)}</dd>
        <dt className="text-muted">혜택 지급 방식</dt>
        <dd className="text-right">
          <Badge>{label('policy', project.benefitPolicy)}</Badge>
        </dd>
      </dl>

      <div className="border-t border-line pt-4">
        {project.status === 'ONGOING' && project.canPledge ? (
          <PledgeBox projectId={project.projectId} />
        ) : project.status === 'APPROVED' ? (
          <p className="text-muted">
            모집 시작 <DateTime value={project.startAt} />
          </p>
        ) : project.status === 'SUCCEEDED' || project.status === 'RELEASED' ? (
          <div className="space-y-2">
            <p className="font-semibold text-brand-700">
              펀딩 성공 · 확정 금액 <Money value={project.raisedAmount} />
            </p>
            {project.status === 'RELEASED' && project.releaseUrl && (
              <a
                href={project.releaseUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 text-brand-700 underline"
              >
                출시된 결과물 보기 <ExternalLink size={14} />
              </a>
            )}
          </div>
        ) : project.status === 'FAILED' ? (
          <p className="text-danger">목표 미달로 후원금이 전액 반환됩니다.</p>
        ) : (
          <p className="text-muted">모집이 종료되었습니다.</p>
        )}
      </div>
    </Card>
  );
}

/** B.5.2 프로젝트 상세 */
export default function ProjectDetailPage() {
  const projectId = Number(useParams().projectId);
  const { data: project, isPending, error, refetch } = useProject(projectId);
  const [tab, setTab] = useState('intro');
  const [broken, setBroken] = useState(false);

  if (isPending) return <Spinner />;
  if (error) return <ErrorBox error={error} onRetry={() => refetch()} />;

  return (
    <div className="space-y-6">
      {project.isTeamMember && (
        <Link
          to={`/manage/projects/${project.projectId}`}
          className="inline-block rounded-lg bg-brand-50 px-3 py-1.5 text-sm font-semibold text-brand-700"
        >
          관리 화면으로 →
        </Link>
      )}
      <header>
        <p className="text-sm font-semibold text-brand-700">
          {label('category', project.category)} · {project.teamName} ·{' '}
          {project.progressStage}
        </p>
        <h1 className="mt-1 text-3xl font-bold">{project.name}</h1>
        <p className="mt-2 text-muted">{project.tagline}</p>
      </header>

      <div className="grid grid-cols-[1fr_360px] gap-8">
        <div className="space-y-6">
          <div className="aspect-video overflow-hidden rounded-2xl bg-gray-100">
            {!broken && (
              <img
                src={project.imageUrl}
                alt=""
                onError={() => setBroken(true)}
                className="h-full w-full object-cover"
              />
            )}
          </div>
          <div className="flex gap-3">
            <a
              href={project.videoUrl}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 rounded-lg border border-line px-3 py-2 text-sm"
            >
              <PlayCircle size={16} /> 소개 영상
            </a>
            {project.demoUrl && (
              <a
                href={project.demoUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 rounded-lg border border-line px-3 py-2 text-sm"
              >
                <ExternalLink size={16} /> 체험판
              </a>
            )}
          </div>
          <Tabs
            value={tab}
            onChange={setTab}
            items={[
              { value: 'intro', label: '소개' },
              { value: 'notices', label: '소식' },
              { value: 'benefits', label: '혜택 안내' },
            ]}
          />
          {tab === 'intro' && (
            <p className="leading-relaxed whitespace-pre-wrap">
              {project.problemDescription}
            </p>
          )}
          {tab === 'notices' && <Notices projectId={project.projectId} />}
          {tab === 'benefits' && <BenefitTable project={project} />}
        </div>
        <SideCard project={project} />
      </div>
    </div>
  );
}
