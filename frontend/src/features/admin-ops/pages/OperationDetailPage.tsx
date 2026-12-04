import { useState } from 'react';
import { Link, useParams } from 'react-router';
import {
  Button,
  Card,
  ConfirmDialog,
  DateTime,
  EmptyState,
  ErrorBox,
  Money,
  NotFound,
  Spinner,
  StatusBadge,
  Table,
  Tabs,
  useToast,
} from '@/shared/ui';
import { label } from '@/shared/lib/format';
import { useOperationDetail, useRetryRefund, useRetrySettlement } from '../api';
export default function OperationDetailPage() {
  const id = Number(useParams().projectId);
  const query = useOperationDetail(id);
  const retry = useRetryRefund(id);
  const payout = useRetrySettlement();
  const [confirmPayout, setConfirmPayout] = useState(false);
  const notify = useToast();
  const [tab, setTab] = useState('refunds');
  const [target, setTarget] = useState<number | 'all' | null>(null);
  if (!Number.isSafeInteger(id) || id <= 0) return <NotFound />;
  if (query.isPending) return <Spinner />;
  if (query.isError)
    return (
      <ErrorBox error={query.error} onRetry={() => void query.refetch()} />
    );
  const d = query.data;
  const openRetry = (value: number | 'all') => {
    retry.reset();
    setTarget(value);
  };
  const confirm = () => {
    if (target !== null)
      retry.mutate(target, {
        onSuccess: (result) => {
          setTarget(null);
          notify(
            `환불 처리 완료 ${result.completed}건 · 실패 ${result.failed}건`,
          );
        },
      });
  };
  const pending = d.refunds.filter((r) => r.status !== 'DONE').length;
  return (
    <div className="space-y-6">
      <Link className="text-brand-700 underline" to="/admin/operations">
        ← 운영 목록
      </Link>
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1>{d.project.name}</h1>
        <Button
          variant="secondary"
          disabled={query.isFetching || retry.isPending || payout.isPending}
          onClick={() => void query.refetch()}
        >
          새로고침
        </Button>
      </div>
      <div className="grid gap-4 md:grid-cols-3">
        <Card>
          <p className="text-muted">모집 결과</p>
          <div className="mt-3">
            <StatusBadge group="projectStatus" code={d.project.status} />
          </div>
        </Card>
        <Card>
          <p className="text-muted">목표 / 확정 금액</p>
          <p className="mt-3 text-lg">
            <Money value={d.project.goalAmount} /> /{' '}
            {d.project.confirmedAmount === null ? (
              '판정 전'
            ) : (
              <Money value={d.project.confirmedAmount} />
            )}
          </p>
        </Card>
        <Card>
          <p className="text-muted">판정 일시</p>
          <p className="mt-3">
            {d.project.judgedAt ? (
              <DateTime value={d.project.judgedAt} />
            ) : (
              '판정 전'
            )}
          </p>
        </Card>
      </div>
      <Tabs
        items={[
          { value: 'refunds', label: '환불' },
          { value: 'settlement', label: '정산' },
          { value: 'jobs', label: '작업 이력' },
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === 'refunds' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p>
              대기·실패 {pending}건 / 전체 {d.refunds.length}건
            </p>
            <Button
              data-testid="refund-retry-all"
              disabled={pending === 0 || retry.isPending}
              onClick={() => openRetry('all')}
            >
              실패·대기 전체 재실행
            </Button>
          </div>
          {d.refunds.length === 0 ? (
            <EmptyState title="목표 미달 환불 대상이 없습니다" />
          ) : (
            <Table>
              <thead>
                <tr>
                  <th>후원자</th>
                  <th>금액</th>
                  <th>상태</th>
                  <th>시도</th>
                  <th>마지막 오류</th>
                  <th>완료 일시</th>
                  <th>처리</th>
                </tr>
              </thead>
              <tbody>
                {d.refunds.map((r) => (
                  <tr key={r.refundId} data-testid={`refund-row-${r.refundId}`}>
                    <td>{r.memberName}</td>
                    <td>
                      <Money value={r.amount} />
                    </td>
                    <td>
                      <StatusBadge group="refundStatus" code={r.status} />
                    </td>
                    <td>{r.attemptCount}회</td>
                    <td className="max-w-xs break-words">
                      {r.lastError ?? '—'}
                    </td>
                    <td>
                      {r.completedAt ? <DateTime value={r.completedAt} /> : '—'}
                    </td>
                    <td>
                      <Button
                        variant="secondary"
                        data-testid={`refund-retry-${r.refundId}`}
                        disabled={r.status === 'DONE' || retry.isPending}
                        onClick={() => openRetry(r.refundId)}
                      >
                        재실행
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </div>
      )}
      {tab === 'settlement' &&
        (d.settlement ? (
          <div className="space-y-4">
            <Card className="space-y-3">
              <StatusBadge
                group="settlementStatus"
                code={d.settlement.status}
              />
              <dl className="grid gap-3 sm:grid-cols-3">
                <div>
                  <dt>총액</dt>
                  <dd>
                    <Money value={d.settlement.grossAmount} />
                  </dd>
                </div>
                <div>
                  <dt>수수료</dt>
                  <dd>
                    <Money value={d.settlement.feeAmount} />
                  </dd>
                </div>
                <div>
                  <dt>지급액</dt>
                  <dd>
                    <Money value={d.settlement.netAmount} />
                  </dd>
                </div>
              </dl>
              <p>수령인: {d.settlement.recipientName ?? '지급 시 확정'}</p>
              {d.settlement.paidAt && (
                <p>
                  지급 일시: <DateTime value={d.settlement.paidAt} />
                </p>
              )}
              <Button
                data-testid="settlement-retry"
                disabled={d.settlement.status === 'PAID' || payout.isPending}
                onClick={() => {
                  payout.reset();
                  setConfirmPayout(true);
                }}
              >
                지급 재실행
              </Button>
              {d.settlement.lastError && (
                <p className="text-danger">{d.settlement.lastError}</p>
              )}
            </Card>
            <h2>포함 결제</h2>
            <Table>
              <thead>
                <tr>
                  <th>결제 번호</th>
                  <th>후원자</th>
                  <th>금액</th>
                </tr>
              </thead>
              <tbody>
                {d.settlementItems.map((i) => (
                  <tr key={i.paymentId}>
                    <td>{i.paymentId}</td>
                    <td>{i.memberName}</td>
                    <td>
                      <Money value={i.amount} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
            <h2>지급 내역</h2>
            {d.settlementTransfers.length === 0 ? (
              <EmptyState title="아직 지급 내역이 없습니다" />
            ) : (
              <Table>
                <thead>
                  <tr>
                    <th>유형</th>
                    <th>수령인</th>
                    <th>금액</th>
                    <th>일시</th>
                  </tr>
                </thead>
                <tbody>
                  {d.settlementTransfers.map((t) => (
                    <tr key={t.type}>
                      <td>{label('transferType', t.type)}</td>
                      <td>{t.toName}</td>
                      <td>
                        <Money value={t.amount} />
                      </td>
                      <td>
                        <DateTime value={t.occurredAt} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
          </div>
        ) : (
          <EmptyState title="정산 대상이 아닙니다" />
        ))}
      {tab === 'jobs' &&
        (d.jobs.length === 0 ? (
          <EmptyState title="작업 이력이 없습니다" />
        ) : (
          <Table>
            <thead>
              <tr>
                <th>작업</th>
                <th>상태</th>
                <th>대상</th>
                <th>완료</th>
                <th>실패</th>
                <th>시작</th>
                <th>종료</th>
              </tr>
            </thead>
            <tbody>
              {d.jobs.map((j) => (
                <tr key={j.jobId}>
                  <td>{label('jobType', j.jobType)}</td>
                  <td>
                    <StatusBadge group="jobStatus" code={j.status} />
                  </td>
                  <td>{j.targetCount}</td>
                  <td>{j.completedCount}</td>
                  <td>{j.failedCount}</td>
                  <td>
                    <DateTime value={j.startedAt} />
                  </td>
                  <td>
                    {j.endedAt ? <DateTime value={j.endedAt} /> : '처리 중'}
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        ))}
      <ConfirmDialog
        open={confirmPayout}
        title="정산 지급을 재실행할까요?"
        loading={payout.isPending}
        onClose={() => setConfirmPayout(false)}
        onConfirm={() => {
          if (d.settlement)
            payout.mutate(d.settlement.settlementId, {
              onSuccess: (result) => {
                setConfirmPayout(false);
                notify(
                  result.status === 'PAID'
                    ? '정산 지급이 완료되었습니다.'
                    : '정산 지급에 실패했습니다. 마지막 오류를 확인해 주세요.',
                );
              },
            });
        }}
      >
        <p>
          수수료를 공제한 <Money value={d.settlement?.netAmount ?? 0} />을 지급
          시점의 대표에게 지급합니다. 완료된 정산은 다시 지급하지 않습니다.
        </p>
        {payout.isError && (
          <div className="mt-4">
            <ErrorBox error={payout.error} />
          </div>
        )}
      </ConfirmDialog>
      <ConfirmDialog
        open={target !== null}
        title="환불을 재실행할까요?"
        loading={retry.isPending}
        onClose={() => setTarget(null)}
        onConfirm={confirm}
      >
        <p>
          {target === 'all'
            ? '이 프로젝트의 대기·실패 환불을 처리합니다.'
            : '선택한 후원금 전액을 원납부자에게 반환합니다.'}{' '}
          완료된 환불은 다시 지급하지 않습니다.
        </p>
        {retry.isError && (
          <div className="mt-4">
            <ErrorBox error={retry.error} />
          </div>
        )}
      </ConfirmDialog>
    </div>
  );
}
