import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Button,
  Card,
  Field,
  Textarea,
  ErrorBox,
  Spinner,
  Table,
  DateTime,
  Money,
  StatusBadge,
  ConfirmDialog,
  useToast,
} from '@/shared/ui';
import { ReviewHistory, formLabels } from '@/features/project-manage';
import { usePendingReviews, useReviewDetail, decideReview } from './api';
export function ReviewListPage() {
  const q = usePendingReviews();
  return (
    <div className="space-y-6">
      <h1>프로젝트 심사</h1>
      {q.isPending ? (
        <Spinner />
      ) : q.isError ? (
        <ErrorBox error={q.error} />
      ) : q.data.length === 0 ? (
        <Card>심사 대기 프로젝트가 없습니다.</Card>
      ) : (
        <Table>
          <thead>
            <tr>
              <th>요청 일시</th>
              <th>프로젝트</th>
              <th>팀</th>
              <th>요청자</th>
              <th>차수</th>
            </tr>
          </thead>
          <tbody>
            {q.data.map((r) => (
              <tr key={`${r.projectId}-${r.round}`}>
                <td>
                  <DateTime value={r.requestedAt} />
                </td>
                <td>
                  <Link
                    className="text-brand-700 underline"
                    to={`/admin/reviews/${r.projectId}`}
                  >
                    {r.projectName}
                  </Link>
                </td>
                <td>{r.teamName}</td>
                <td>{r.requesterName}</td>
                <td>{r.round}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </div>
  );
}
export function ReviewDetailPage() {
  const id = Number(useParams().projectId),
    q = useReviewDetail(id),
    client = useQueryClient(),
    navigate = useNavigate(),
    toast = useToast();
  const [decision, setDecision] = useState('APPROVED'),
    [reason, setReason] = useState(''),
    [open, setOpen] = useState(false);
  const save = useMutation({
    mutationFn: () => decideReview(id, decision, reason.trim() || null),
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: ['adminReviews'] });
      await client.invalidateQueries({ queryKey: ['projectManage', id] });
      toast('심사 결정을 저장했습니다.');
      navigate('/admin/reviews');
    },
  });
  if (q.isPending) return <Spinner />;
  if (q.isError) return <ErrorBox error={q.error} />;
  const d = q.data;
  return (
    <div className="space-y-6">
      <h1>{d.project.name} 심사</h1>
      <p>
        {d.project.teamName} ·{' '}
        <StatusBadge group="projectStatus" code={d.project.status} />
      </p>
      <div className="grid gap-6 xl:grid-cols-[1.3fr_1fr]">
        <div className="space-y-5">
          <Card>
            <h2>제출 내용</h2>
            <img
              src={d.project.imageUrl}
              alt="프로젝트 대표 이미지"
              className="my-4 max-h-64 rounded-xl object-contain"
            />
            <dl className="space-y-4">
              {(Object.keys(formLabels) as (keyof typeof formLabels)[]).map(
                (key) => (
                  <div key={key}>
                    <dt className="font-semibold">{formLabels[key]}</dt>
                    <dd className="whitespace-pre-wrap break-words text-muted">
                      {key === 'goalAmount' ? (
                        <Money value={d.project[key]} />
                      ) : key === 'startAt' || key === 'endAt' ? (
                        <DateTime value={d.project[key]} />
                      ) : (
                        String(d.project[key] ?? '—')
                      )}
                    </dd>
                  </div>
                ),
              )}
            </dl>
          </Card>
          <Card>
            <h2>혜택 그룹</h2>
            <Table>
              <thead>
                <tr>
                  <th>최소 금액</th>
                  <th>이름·설명</th>
                  <th>인원</th>
                </tr>
              </thead>
              <tbody>
                {d.benefits.map((b) => (
                  <tr key={b.minAmount}>
                    <td>
                      <Money value={b.minAmount} />
                    </td>
                    <td>
                      {b.name}
                      <p>{b.description}</p>
                    </td>
                    <td>{b.capacity ?? '무제한'}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          </Card>
        </div>
        <div className="space-y-5">
          <Card>
            <h2>심사 이력</h2>
            <ReviewHistory reviews={d.reviews} />
          </Card>
          {d.project.status === 'IN_REVIEW' && (
            <Card>
              <form
                className="space-y-4"
                onSubmit={(e) => {
                  e.preventDefault();
                  setOpen(true);
                }}
              >
                <h2>심사 결정</h2>
                {[
                  ['APPROVED', '승인'],
                  ['REVISION', '보완 요청'],
                  ['REJECTED', '반려'],
                ].map(([value, label]) => (
                  <label className="mr-4 inline-flex gap-2" key={value}>
                    <input
                      data-testid={`review-decision-${value}`}
                      type="radio"
                      name="decision"
                      checked={decision === value}
                      onChange={() => setDecision(value)}
                    />
                    {label}
                  </label>
                ))}
                <Field htmlFor="review-reason" label="심사 사유">
                  <Textarea
                    id="review-reason"
                    required={decision !== 'APPROVED'}
                    maxLength={500}
                    value={reason}
                    onChange={(e) => setReason(e.target.value)}
                  />
                </Field>
                {decision === 'REJECTED' && (
                  <p className="text-danger">
                    등록비 10,000원이 원 납부자 {d.regFeePayer?.name}님에게
                    반환됩니다.
                  </p>
                )}
                <Button data-testid="review-decision-submit" type="submit">
                  결정 저장
                </Button>
              </form>
            </Card>
          )}
        </div>
      </div>
      <ConfirmDialog
        open={open}
        title="심사 결정 저장"
        loading={save.isPending}
        onClose={() => setOpen(false)}
        onConfirm={() => save.mutate()}
      >
        <p>
          {decision === 'REJECTED'
            ? `등록비 10,000원을 원 납부자 ${d.regFeePayer?.name}님에게 반환하고 반려합니다.`
            : '이 결정으로 심사를 완료합니다.'}
        </p>
        {save.isError && <ErrorBox error={save.error} />}
      </ConfirmDialog>
    </div>
  );
}
