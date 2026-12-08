import { useParams } from 'react-router';
import {
  Button,
  Card,
  DateTime,
  EmptyState,
  ErrorBox,
  Money,
  NotFound,
  ProgressBar,
  Spinner,
  StatusBadge,
  Table,
} from '@/shared/ui';
import { label } from '@/shared/lib/format';
import { useSettlement } from '../api';
import {
  useProjectManage,
  ProjectManageHeader,
  ReleasePanel,
} from '@/features/project-manage';

function publicUrl(value: string | null) {
  if (!value) return null;
  try {
    const url = new URL(value);
    return ['http:', 'https:'].includes(url.protocol) ? url.href : null;
  } catch {
    return null;
  }
}

export default function SettlementPage() {
  const id = Number(useParams().projectId);
  const query = useSettlement(id);
  const project = useProjectManage(id);
  if (!Number.isSafeInteger(id) || id <= 0) return <NotFound />;
  if (query.isPending) return <Spinner />;
  if (query.isError)
    return (
      <ErrorBox error={query.error} onRetry={() => void query.refetch()} />
    );
  const d = query.data;
  const settlement = d.settlement;
  const refund = d.refundProgress;
  const successful = ['SUCCEEDED', 'RELEASED'].includes(d.status);
  const releaseUrl = publicUrl(d.releaseUrl);
  return (
    <div className="space-y-6">
      {project.data && <ProjectManageHeader project={project.data} />}
      {project.isError && <ErrorBox error={project.error} />}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1>펀딩 결과·정산</h1>
        <Button
          variant="secondary"
          disabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          새로고침
        </Button>
      </div>
      {d.judgedAt === null && (
        <Card>
          <p>
            {d.status === 'REJECTED'
              ? '심사에서 반려된 프로젝트입니다. 펀딩 정산 대상이 아닙니다.'
              : '모집 종료 후 결과가 표시됩니다.'}
          </p>
        </Card>
      )}
      <div className="grid gap-4 lg:grid-cols-3">
        <Card>
          <h2>목표 금액</h2>
          <p className="mt-3 text-xl">
            <Money value={d.goalAmount} />
          </p>
        </Card>
        <Card>
          <h2>확정 후원액</h2>
          <p className="my-3 text-xl">
            {d.confirmedAmount === null ? (
              '판정 전'
            ) : (
              <Money value={d.confirmedAmount} />
            )}
          </p>
          {d.confirmedAmount !== null && (
            <ProgressBar
              percent={
                Math.round((d.confirmedAmount / d.goalAmount) * 1000) / 10
              }
            />
          )}
        </Card>
        <Card>
          <h2>모집 결과</h2>
          <div className="mt-3">
            <StatusBadge group="projectStatus" code={d.status} />
          </div>
          {d.judgedAt && (
            <p className="mt-3 text-sm text-muted">
              판정: <DateTime value={d.judgedAt} />
            </p>
          )}
        </Card>
      </div>
      {successful &&
        (settlement ? (
          <Card className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2>정산 내역</h2>
              <StatusBadge group="settlementStatus" code={settlement.status} />
            </div>
            <dl className="grid gap-4 sm:grid-cols-3">
              <div>
                <dt className="text-muted">후원 총액</dt>
                <dd className="mt-2 text-xl">
                  <Money value={settlement.grossAmount} />
                </dd>
              </div>
              <div>
                <dt className="text-muted">수수료</dt>
                <dd className="mt-2 text-xl">
                  <Money value={settlement.feeAmount} />
                </dd>
              </div>
              <div>
                <dt className="text-muted">대표 지급액</dt>
                <dd
                  data-testid="settlement-net"
                  className="mt-2 text-xl font-bold text-brand-700"
                >
                  <Money value={settlement.netAmount} />
                </dd>
              </div>
            </dl>
            <p className="text-sm text-muted">
              <Money value={settlement.grossAmount} /> ×{' '}
              {Number((settlement.feeRate * 100).toFixed(2))}% ={' '}
              <Money value={settlement.feeAmount} /> (원 미만 버림) → 지급{' '}
              <Money value={settlement.netAmount} />
            </p>
            <p>
              수령인:{' '}
              {settlement.recipientName ?? '지급 시점의 대표로 확정됩니다.'}
            </p>
            {settlement.paidAt && (
              <p>
                지급 일시: <DateTime value={settlement.paidAt} />
              </p>
            )}
            {settlement.status === 'FAILED' && (
              <p role="status" className="text-danger">
                지급 실패 — 관리자 확인 중입니다.
              </p>
            )}
            {settlement.status === 'PENDING' && (
              <p role="status" className="text-muted">
                정산 지급을 기다리고 있습니다.
              </p>
            )}
          </Card>
        ) : (
          <Card>
            <p>정산 내역을 준비하고 있습니다. 잠시 후 새로고침해 주세요.</p>
          </Card>
        ))}
      {d.status === 'FAILED' && (
        <Card className="space-y-4">
          <h2>목표 미달 — 후원금 전액 반환</h2>
          {refund && refund.total > 0 ? (
            <>
              <p data-testid="settlement-refund-progress">
                환불 완료 {refund.done} / 전체 {refund.total}건
              </p>
              <div
                role="progressbar"
                aria-label="환불 완료율"
                aria-valuenow={Math.round((refund.done / refund.total) * 100)}
                aria-valuemin={0}
                aria-valuemax={100}
                className="h-2 overflow-hidden rounded-full bg-gray-100"
              >
                <div
                  className="h-full bg-brand-600"
                  style={{
                    width: `${Math.min(100, (refund.done / refund.total) * 100)}%`,
                  }}
                />
              </div>
              <p>
                대기 {refund.pending}건 · 실패 {refund.failed}건
              </p>
              {refund.failed > 0 && (
                <p className="text-danger">
                  실패한 환불은 관리자가 확인 후 재처리합니다.
                </p>
              )}
            </>
          ) : (
            <p>반환할 후원금이 없습니다.</p>
          )}
        </Card>
      )}
      {successful && (
        <Card className="space-y-3">
          <h2>출시·공개</h2>
          {d.status === 'RELEASED' ? (
            <>
              <p>출시·공개가 등록되었습니다.</p>
              {d.releasedAt && (
                <p>
                  <DateTime value={d.releasedAt} />
                </p>
              )}
              {releaseUrl && (
                <a
                  className="text-brand-700 underline break-all"
                  href={releaseUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  출시·공개 링크 보기
                </a>
              )}
            </>
          ) : (
            <>
              <p>출시·공개 등록은 정산 지급과 별개로 진행합니다.</p>
              {d.isLeader && <ReleasePanel projectId={id} />}
              <p className="text-muted">
                {!d.isLeader && '대표만 출시·공개를 등록할 수 있습니다.'}
              </p>
            </>
          )}
        </Card>
      )}
      <h2>처리 이력</h2>
      {d.jobs.length === 0 ? (
        <EmptyState title="아직 처리 이력이 없습니다" />
      ) : (
        <Table>
          <thead>
            <tr>
              <th>작업</th>
              <th>상태</th>
              <th>시작</th>
              <th>종료</th>
            </tr>
          </thead>
          <tbody>
            {d.jobs.map((job, index) => (
              <tr key={`${job.jobType}-${job.startedAt}-${index}`}>
                <td>{label('jobType', job.jobType)}</td>
                <td>
                  <StatusBadge group="jobStatus" code={job.status} />
                </td>
                <td>
                  <DateTime value={job.startedAt} />
                </td>
                <td>
                  {job.endedAt ? <DateTime value={job.endedAt} /> : '처리 중'}
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </div>
  );
}
