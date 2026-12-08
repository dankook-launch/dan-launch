import { useState, type FormEvent } from 'react';
import { BulkCodeForm } from '../BulkCodeForm';
import { Link, useParams } from 'react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Button,
  Card,
  ConfirmDialog,
  DateTime,
  EmptyState,
  ErrorBox,
  Field,
  Modal,
  Money,
  NotFound,
  Select,
  Spinner,
  StatusBadge,
  Table,
  Textarea,
  useToast,
} from '@/shared/ui';
import {
  downloadRewards,
  useRewardAction,
  useRewardGroups,
  useRewardRows,
  type RewardCommand,
  type RewardFilter,
  type RewardGroup,
  type RewardRow,
} from '../api';

export default function RewardsPage() {
  const id = Number(useParams().projectId);
  if (!Number.isSafeInteger(id) || id <= 0) return <NotFound />;
  return <ProjectRewards key={id} projectId={id} />;
}

function ProjectRewards({ projectId }: { projectId: number }) {
  const query = useRewardGroups(projectId);
  const client = useQueryClient();
  const [selectedGroup, setSelectedGroup] = useState<number | null>(null);
  if (query.isPending) return <Spinner />;
  if (query.isError)
    return (
      <ErrorBox error={query.error} onRetry={() => void query.refetch()} />
    );
  const { groups, rewardEnabled } = query.data;
  const group = groups.find((g) => g.minAmount === selectedGroup) ?? groups[0];
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1>리워드 지급</h1>
          <p className="mt-2 text-sm text-muted">
            혜택별 후원자를 확인하고 지급 상태를 관리하세요.
          </p>
        </div>
        <Button
          variant="secondary"
          disabled={query.isFetching}
          onClick={() =>
            void client.invalidateQueries({ queryKey: ['rewards', projectId] })
          }
        >
          새로고침
        </Button>
      </div>
      {!rewardEnabled && (
        <Card>
          <p role="status">
            펀딩 성공 후 리워드를 지급할 수 있습니다. 현재 목록은 읽기
            전용입니다.
          </p>
        </Card>
      )}
      {groups.length === 0 ? (
        <Card>
          <EmptyState title="리워드 지급 대상이 없습니다" />
          <Link
            className="text-brand-700 underline"
            to={`/manage/projects/${projectId}/settlement`}
          >
            펀딩 결과·환불 진행 확인
          </Link>
        </Card>
      ) : (
        <>
          <div
            aria-label="혜택 그룹"
            className="flex flex-wrap gap-3 border-b border-line pb-4"
          >
            {groups.map((g) => (
              <Button
                key={g.minAmount}
                variant={
                  group.minAmount === g.minAmount ? 'primary' : 'secondary'
                }
                aria-pressed={group.minAmount === g.minAmount}
                data-testid={`reward-tab-${g.minAmount}`}
                onClick={() => setSelectedGroup(g.minAmount)}
              >
                {g.name} · 미지급 {g.undelivered} / 전체 {g.total}
              </Button>
            ))}
          </div>
          <RewardGroupPanel
            key={`${group.minAmount}:${rewardEnabled}`}
            projectId={projectId}
            group={group}
            rewardEnabled={rewardEnabled}
            refreshing={query.isFetching}
          />
        </>
      )}
    </div>
  );
}

function RewardGroupPanel(props: {
  projectId: number;
  group: RewardGroup;
  rewardEnabled: boolean;
  refreshing: boolean;
}) {
  const [filter, setFilter] = useState<RewardFilter>('ALL');
  return (
    <div className="space-y-4">
      {props.rewardEnabled && (
        <BulkCodeForm
          projectId={props.projectId}
          minAmount={props.group.minAmount}
        />
      )}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2>{props.group.name}</h2>
          <p className="text-sm text-muted">
            혜택 기준 <Money value={props.group.minAmount} />
          </p>
        </div>
        <div className="w-48">
          <Field label="지급 상태" htmlFor="reward-filter">
            <Select
              id="reward-filter"
              value={filter}
              onChange={(e) => setFilter(e.target.value as RewardFilter)}
            >
              <option value="ALL">전체</option>
              <option value="UNDELIVERED">미지급</option>
              <option value="SENT">발송 완료</option>
              <option value="FAILED">발송 실패</option>
              <option value="DIRECT_DONE">외부 지급 완료</option>
            </Select>
          </Field>
        </div>
      </div>
      <RewardRows key={filter} {...props} filter={filter} />
    </div>
  );
}

function RewardRows({
  projectId,
  group,
  rewardEnabled,
  refreshing,
  filter,
}: {
  projectId: number;
  group: RewardGroup;
  rewardEnabled: boolean;
  refreshing: boolean;
  filter: RewardFilter;
}) {
  const query = useRewardRows(projectId, group.minAmount, filter);
  const action = useRewardAction(projectId);
  const client = useQueryClient();
  const toast = useToast();
  const [selected, setSelected] = useState<number[]>([]);
  const [editor, setEditor] = useState<RewardRow | null>(null);
  const [confirm, setConfirm] = useState<RewardCommand | null>(null);
  const download = useMutation({
    mutationFn: () => downloadRewards(projectId, group.minAmount),
    onError: () => {
      void client.invalidateQueries({ queryKey: ['rewards', projectId] });
    },
  });
  if (query.isPending) return <Spinner />;
  if (query.isError)
    return (
      <ErrorBox error={query.error} onRetry={() => void query.refetch()} />
    );
  const rows = query.data;
  const eligible = rows
    .filter((r) => r.deliveryId === null)
    .map((r) => r.pledgeId);
  const selection = selected.filter((id) => eligible.includes(id));
  const busy = action.isPending || refreshing || query.isFetching;
  const writable = rewardEnabled && !busy;
  function submit(command: RewardCommand) {
    if (!writable) return;
    action.mutate(command, {
      onSuccess: (result) => {
        setEditor(null);
        setConfirm(null);
        setSelected([]);
        if ('done' in result)
          toast(
            `외부 지급 완료 ${result.done}명 · 기존 지급 제외 ${result.skipped}명`,
          );
        else if (result.deliveryStatus === 'FAILED')
          toast(
            '발송 실패로 기록되었습니다. 코드는 보관되며 재발송할 수 있습니다.',
          );
        else
          toast(
            command.type === 'edit'
              ? '리워드 정보를 저장했습니다.'
              : '리워드 처리 결과를 저장했습니다.',
          );
      },
      onError: () => {
        setConfirm(null);
      },
    });
  }
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-muted">조회 {rows.length}명 · 후원일순</p>
        <div className="flex flex-wrap gap-2">
          <Button
            variant="secondary"
            data-testid="reward-csv"
            loading={download.isPending}
            disabled={busy}
            onClick={() => download.mutate()}
          >
            CSV 내려받기
          </Button>
          {rewardEnabled && (
            <Button
              disabled={!writable || selection.length === 0}
              data-testid="reward-direct-selected"
              onClick={() =>
                setConfirm({
                  type: 'direct',
                  minAmount: group.minAmount,
                  pledgeIds: selection,
                })
              }
            >
              선택 외부 지급 완료 ({selection.length})
            </Button>
          )}
        </div>
      </div>
      <p className="text-xs text-muted">
        CSV에는 현재 상태 필터와 관계없이 이 혜택의 전체 유효 후원자가
        포함됩니다.
      </p>
      {action.isError && <ErrorBox error={action.error} />}
      {download.isError && <ErrorBox error={download.error} />}
      {rows.length === 0 ? (
        <EmptyState title="조건에 맞는 후원자가 없습니다" />
      ) : (
        <Table>
          <thead>
            <tr>
              {rewardEnabled && (
                <th>
                  <input
                    type="checkbox"
                    aria-label="현재 목록의 미지급 대상 전체 선택"
                    disabled={!writable || eligible.length === 0}
                    checked={
                      eligible.length > 0 &&
                      selection.length === eligible.length
                    }
                    onChange={(e) =>
                      setSelected(e.target.checked ? eligible : [])
                    }
                  />
                </th>
              )}
              <th>후원자</th>
              <th>후원액·후원일</th>
              <th>지급 상태</th>
              <th>코드·링크</th>
              <th>발송 횟수</th>
              {rewardEnabled && <th>동작</th>}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.pledgeId} data-testid={`reward-row-${r.pledgeId}`}>
                {rewardEnabled && (
                  <td>
                    <input
                      type="checkbox"
                      aria-label={`${r.name} 후원 ${r.pledgeId} 선택`}
                      disabled={!writable || r.deliveryId !== null}
                      checked={selection.includes(r.pledgeId)}
                      onChange={(e) =>
                        setSelected(
                          e.target.checked
                            ? [...selected, r.pledgeId]
                            : selected.filter((id) => id !== r.pledgeId),
                        )
                      }
                    />
                  </td>
                )}
                <td>
                  <p className="font-semibold">{r.name}</p>
                  <p className="mt-1 text-xs text-muted break-all">{r.email}</p>
                </td>
                <td>
                  <Money value={r.amount} />
                  <p className="mt-1 text-xs text-muted">
                    <DateTime value={r.pledgedAt} />
                  </p>
                </td>
                <td>
                  <StatusBadge group="deliveryStatus" code={r.deliveryStatus} />
                  {r.deliveredAt && (
                    <p className="mt-2 text-xs text-muted">
                      <DateTime value={r.deliveredAt} />
                    </p>
                  )}
                </td>
                <td className="max-w-52">
                  <span className="whitespace-pre-wrap break-all">
                    {r.codeUrl ?? '—'}
                  </span>
                </td>
                <td>{r.attempts}회</td>
                {rewardEnabled && (
                  <td>
                    <div className="flex min-w-36 flex-col gap-2">
                      {r.deliveryId === null ? (
                        <>
                          <Button
                            variant="secondary"
                            disabled={!writable}
                            onClick={() => {
                              action.reset();
                              setEditor(r);
                            }}
                          >
                            코드 입력·발송
                          </Button>
                          <Button
                            variant="ghost"
                            disabled={!writable}
                            onClick={() =>
                              setConfirm({
                                type: 'create',
                                pledgeId: r.pledgeId,
                                minAmount: r.minAmount,
                                method: 'DIRECT',
                                codeUrl: null,
                                memo: null,
                              })
                            }
                          >
                            외부 지급 완료
                          </Button>
                        </>
                      ) : (
                        <>
                          {r.method === 'EMAIL' &&
                            r.deliveryStatus === 'FAILED' && (
                              <Button
                                disabled={!writable}
                                data-testid={`reward-resend-${r.deliveryId}`}
                                onClick={() =>
                                  setConfirm({
                                    type: 'resend',
                                    deliveryId: r.deliveryId!,
                                  })
                                }
                              >
                                재발송
                              </Button>
                            )}
                          <Button
                            variant="secondary"
                            disabled={!writable}
                            onClick={() => {
                              action.reset();
                              setEditor(r);
                            }}
                          >
                            수정
                          </Button>
                        </>
                      )}
                    </div>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      {editor && rewardEnabled && (
        <RewardEditor
          key={`${editor.pledgeId}:${editor.deliveryId}`}
          row={editor}
          busy={busy}
          loading={action.isPending}
          error={action.isError ? action.error : null}
          onClose={() => {
            if (!action.isPending) setEditor(null);
          }}
          onSave={submit}
        />
      )}
      <ConfirmDialog
        open={confirm !== null && rewardEnabled}
        title={
          confirm?.type === 'resend' ? '리워드 재발송' : '외부 지급 완료 확인'
        }
        loading={busy}
        onClose={() => setConfirm(null)}
        onConfirm={() => {
          if (confirm) submit(confirm);
        }}
      >
        <p>
          {confirm?.type === 'resend'
            ? '저장된 코드·링크로 다시 발송합니다.'
            : `${confirm?.type === 'direct' ? confirm.pledgeIds.length : 1}명의 혜택을 외부에서 전달했나요? 완료 기록을 남깁니다.`}
        </p>
      </ConfirmDialog>
    </div>
  );
}

function RewardEditor({
  row,
  busy,
  loading,
  error,
  onClose,
  onSave,
}: {
  row: RewardRow;
  busy: boolean;
  loading: boolean;
  error: unknown;
  onClose: () => void;
  onSave: (c: RewardCommand) => void;
}) {
  const [code, setCode] = useState(row.codeUrl ?? '');
  const [memo, setMemo] = useState(row.memo ?? '');
  const [resend, setResend] = useState(false);
  const [validation, setValidation] = useState('');
  const email = row.deliveryId === null || row.method === 'EMAIL';
  function save(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    if (email && !code.trim()) {
      setValidation('코드·링크를 입력해 주세요.');
      return;
    }
    if (code.length > 500 || memo.length > 500) {
      setValidation('코드와 메모는 각각 500자 이내로 입력해 주세요.');
      return;
    }
    setValidation('');
    onSave(
      row.deliveryId === null
        ? {
            type: 'create',
            pledgeId: row.pledgeId,
            minAmount: row.minAmount,
            method: 'EMAIL',
            codeUrl: code,
            memo: memo || null,
          }
        : {
            type: 'edit',
            deliveryId: row.deliveryId,
            codeUrl: code || null,
            memo: memo || null,
            resend: email && resend,
          },
    );
  }
  return (
    <Modal
      open
      title={row.deliveryId === null ? '코드 입력·발송' : '리워드 수정'}
      onClose={onClose}
    >
      <form onSubmit={save} className="space-y-4">
        <p>
          {row.name} · {row.email}
        </p>
        <Field
          label={`코드·링크${email ? ' (필수)' : ''}`}
          htmlFor="reward-code"
          error={validation}
        >
          <Textarea
            id="reward-code"
            value={code}
            maxLength={500}
            rows={3}
            disabled={busy}
            onChange={(e) => setCode(e.target.value)}
          />
        </Field>
        <Field label="메모" htmlFor="reward-memo">
          <Textarea
            id="reward-memo"
            value={memo}
            maxLength={500}
            rows={2}
            disabled={busy}
            onChange={(e) => setMemo(e.target.value)}
          />
        </Field>
        {row.deliveryId !== null && email && (
          <label className="flex items-center gap-2">
            <input
              type="checkbox"
              checked={resend}
              disabled={busy}
              onChange={(e) => setResend(e.target.checked)}
            />
            저장 후 재발송
          </label>
        )}
        {error != null && <ErrorBox error={error} />}
        <div className="flex justify-end gap-2">
          <Button variant="secondary" disabled={loading} onClick={onClose}>
            취소
          </Button>
          <Button type="submit" disabled={busy} loading={loading}>
            {row.deliveryId === null ? '발송' : '저장'}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
