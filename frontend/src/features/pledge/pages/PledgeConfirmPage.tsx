import { useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { AlertTriangle } from 'lucide-react';
import { ApiErrorException } from '@/shared/api/types';
import { useIdempotencyKey } from '@/shared/api/idempotency';
import { label } from '@/shared/lib/format';
import { Button, Card, ErrorBox, Input, Money, Spinner } from '@/shared/ui';
import { BenefitTargetList, type Preview } from '@/features/explore';
import { createPledge, invalidateAfterPledge, usePledgePreview } from '../api';

type Failure =
  | { kind: 'changed'; preview: Preview; changed: number[] }
  | { kind: 'insufficient'; balance: number }
  | { kind: 'closed' }
  | { kind: 'busy' }
  | { kind: 'other'; error: unknown };

function diff(a: number[], b: number[]) {
  return [
    ...a.filter((x) => !b.includes(x)),
    ...b.filter((x) => !a.includes(x)),
  ];
}

/** B.5.3 후원 확인 (UI-05) */
export default function PledgeConfirmPage() {
  const projectId = Number(useParams().projectId);
  const [params, setParams] = useSearchParams();
  const amount = Math.max(0, Number(params.get('amount')) || 0);
  const [draft, setDraft] = useState(String(amount || ''));
  const {
    data: preview,
    isPending,
    error,
    refetch,
  } = usePledgePreview(projectId, amount);
  const { key, renew } = useIdempotencyKey();
  const [submitting, setSubmitting] = useState(false);
  const [failure, setFailure] = useState<Failure | null>(null);
  const client = useQueryClient();
  const navigate = useNavigate();

  // BENEFIT_CHANGED 이후에는 서버가 돌려준 최신 미리보기를 화면 목록으로 쓴다
  const shown: Preview | undefined =
    failure?.kind === 'changed' ? failure.preview : preview;

  function changeAmount() {
    const next = Number(draft.replace(/[^0-9]/g, '')) || 0;
    setFailure(null);
    renew();
    setParams({ amount: String(next) }, { replace: true });
  }

  async function confirm() {
    if (!shown) return;
    setSubmitting(true);
    try {
      const result = await createPledge(
        projectId,
        { amount, expectedMinAmounts: shown.targetMinAmounts },
        key,
      );
      renew();
      await invalidateAfterPledge(client, projectId);
      navigate(`/pledges/${result.pledgeId}/result`, { replace: true });
    } catch (e) {
      if (!(e instanceof ApiErrorException)) {
        setFailure({ kind: 'other', error: e });
      } else if (e.code === 'BENEFIT_CHANGED') {
        const next = e.details.preview as Preview;
        setFailure({
          kind: 'changed',
          preview: next,
          changed: diff(shown.targetMinAmounts, next.targetMinAmounts),
        });
        renew(); // 재확인은 새 요청 키로
      } else if (e.code === 'INSUFFICIENT_BALANCE') {
        setFailure({
          kind: 'insufficient',
          balance: Number(e.details.balance ?? 0),
        });
        renew();
      } else if (e.code === 'PROJECT_NOT_OPEN') {
        setFailure({ kind: 'closed' });
      } else if (
        e.code === 'BUSY' ||
        e.code === 'NETWORK_ERROR' ||
        e.status === 0
      ) {
        setFailure({ kind: 'busy' }); // 같은 키로 재시도
      } else {
        setFailure({ kind: 'other', error: e });
        renew();
      }
    } finally {
      setSubmitting(false);
    }
  }

  if (amount < 1000)
    return (
      <ErrorBox error={new Error('후원 금액은 1,000원 이상이어야 합니다.')} />
    );
  if (isPending) return <Spinner />;
  if (error) return <ErrorBox error={error} onRetry={() => refetch()} />;
  if (!shown) return null;

  const balance =
    failure?.kind === 'insufficient' ? failure.balance : preview.balance;
  const short = Math.max(0, amount - balance);
  const insufficient = failure?.kind === 'insufficient' || preview.insufficient;
  const closed = failure?.kind === 'closed' || !preview.open;

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <h1 className="text-2xl font-bold">후원 확인</h1>

      {failure?.kind === 'changed' && (
        <div
          role="alert"
          data-testid="benefit-changed-alert"
          className="flex gap-3 rounded-xl border border-yellow-300 bg-yellow-50 p-4"
        >
          <AlertTriangle className="shrink-0 text-warn" />
          <div>
            <p className="font-semibold">
              선착순 마감으로 받을 혜택이 바뀌었습니다
            </p>
            <p className="text-sm">
              차감액 <b>0원</b> — 아직 결제되지 않았습니다. 바뀐 혜택을 확인하고
              다시 확정해 주세요.
            </p>
          </div>
        </div>
      )}
      {failure?.kind === 'insufficient' && (
        <div
          role="alert"
          className="rounded-xl border border-red-200 bg-red-50 p-4 text-danger"
        >
          잔액이 부족합니다 (현재 <Money value={failure.balance} />
          ). 차감액 <b>0원</b>
        </div>
      )}
      {closed && (
        <div
          role="alert"
          className="rounded-xl border border-line bg-gray-50 p-4"
        >
          모집이 종료되었습니다.{' '}
          <Link
            to={`/projects/${projectId}`}
            className="text-brand-700 underline"
          >
            상세로 돌아가기
          </Link>
        </div>
      )}
      {failure?.kind === 'busy' && (
        <div
          role="alert"
          className="rounded-xl border border-line bg-blue-50 p-4 text-info"
        >
          요청이 몰렸습니다. 다시 시도해 주세요. (같은 요청으로 다시 보내므로 두
          번 결제되지 않습니다)
        </div>
      )}
      {failure?.kind === 'other' && <ErrorBox error={failure.error} />}

      <Card className="space-y-5">
        <div className="flex items-end gap-3">
          <div className="flex-1">
            <label
              htmlFor="amount"
              className="mb-1 block text-sm font-semibold"
            >
              후원 금액
            </label>
            <Input
              id="amount"
              inputMode="numeric"
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              className="text-right text-lg font-semibold"
            />
          </div>
          <Button
            variant="secondary"
            onClick={changeAmount}
            disabled={submitting}
          >
            금액 변경
          </Button>
        </div>

        <p className="text-sm text-muted">
          혜택 지급 방식{' '}
          <b className="text-ink">{label('policy', shown.policy)}</b>
        </p>

        <div>
          <p className="mb-2 font-semibold">받을 혜택</p>
          <BenefitTargetList
            benefits={shown.benefits}
            cheerOnly={shown.cheerOnly}
            highlight={failure?.kind === 'changed' ? failure.changed : []}
          />
        </div>

        <dl className="grid grid-cols-2 gap-y-2 border-t border-line pt-4">
          <dt className="text-muted">현재 잔액</dt>
          <dd className="text-right">
            <Money value={balance} />
          </dd>
          <dt className="text-muted">후원 금액</dt>
          <dd className="text-right">
            <Money value={-amount} sign />
          </dd>
          <dt className="font-semibold">예상 잔액</dt>
          <dd
            className={
              insufficient
                ? 'text-right font-bold text-danger'
                : 'text-right font-bold'
            }
          >
            <Money value={balance - amount} />
          </dd>
        </dl>

        {insufficient && (
          <p className="rounded-lg bg-red-50 p-3 text-sm text-danger">
            잔액이 <Money value={short} /> 부족합니다.{' '}
            <Link
              to={`/me/wallet?charge=${short}`}
              className="font-semibold underline"
            >
              지갑 충전하기
            </Link>
          </p>
        )}

        <Button
          className="w-full"
          loading={submitting}
          disabled={closed || insufficient}
          onClick={confirm}
          data-testid="pledge-confirm-button"
        >
          {failure?.kind === 'busy'
            ? '다시 시도'
            : `${amount.toLocaleString('ko-KR')}원 후원 확정`}
        </Button>
      </Card>
    </div>
  );
}
