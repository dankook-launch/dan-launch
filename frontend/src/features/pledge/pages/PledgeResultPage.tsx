import { Link, useNavigate, useParams } from 'react-router';
import { CheckCircle2 } from 'lucide-react';
import { Button, Card, DateTime, ErrorBox, Money, Spinner } from '@/shared/ui';
import { usePledgeResult } from '../api';

/** B.5.4 후원 완료 */
export default function PledgeResultPage() {
  const pledgeId = Number(useParams().pledgeId);
  const { data, isPending, error, refetch } = usePledgeResult(pledgeId);
  const navigate = useNavigate();
  if (isPending) return <Spinner />;
  if (error) return <ErrorBox error={error} onRetry={() => refetch()} />;

  return (
    <div className="mx-auto max-w-xl" data-testid="pledge-result">
      <Card className="space-y-5 text-center">
        <CheckCircle2 className="mx-auto text-brand-600" size={56} />
        <h1 className="text-2xl font-bold">후원이 완료되었습니다</h1>
        <p className="text-muted">
          <Link to={`/projects/${data.projectId}`} className="underline">
            {data.projectName}
          </Link>{' '}
          · <DateTime value={data.pledgedAt} />
        </p>
        <dl className="grid grid-cols-2 gap-y-2 rounded-xl bg-brand-50 p-4 text-left">
          <dt className="text-muted">확정 후원액</dt>
          <dd className="text-right font-semibold">
            <Money value={data.amount} />
          </dd>
          <dt className="text-muted">실제 차감액</dt>
          <dd className="text-right">
            <Money value={data.deducted} />
          </dd>
          <dt className="text-muted">처리 후 잔액</dt>
          <dd className="text-right">
            <Money value={data.balanceAfter} />
          </dd>
        </dl>
        <div className="text-left">
          <p className="mb-2 font-semibold">배정된 혜택</p>
          {data.grantedBenefits.length === 0 ? (
            <p className="text-sm text-muted">혜택 없는 응원 후원입니다.</p>
          ) : (
            <ul className="space-y-1">
              {data.grantedBenefits.map((b) => (
                <li
                  key={b.minAmount}
                  className="rounded-lg border border-line px-3 py-2"
                >
                  {b.name}
                </li>
              ))}
            </ul>
          )}
        </div>
        <div className="flex gap-2">
          <Button className="flex-1" onClick={() => navigate('/me/pledges')}>
            내 후원 보기
          </Button>
          <Button
            variant="secondary"
            className="flex-1"
            onClick={() => navigate('/projects')}
          >
            다른 프로젝트 둘러보기
          </Button>
        </div>
      </Card>
    </div>
  );
}
