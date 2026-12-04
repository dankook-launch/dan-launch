import { useState } from 'react';
import { Link } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { Copy } from 'lucide-react';
import { useIdempotencyKey } from '@/shared/api/idempotency';
import { ApiErrorException } from '@/shared/api/types';
import { errorMessage } from '@/shared/api/errors';
import { won } from '@/shared/lib/format';
import {
  Badge,
  Button,
  Card,
  ConfirmDialog,
  DateTime,
  Money,
  StatusBadge,
  useToast,
} from '@/shared/ui';
import { invalidateAfterPledge } from '@/features/pledge';
import { cancelPledge, type MyPledge, type MyPledgeBenefit } from '../api';

function refundText(p: MyPledge) {
  if (p.status === 'CANCELED') return '취소 · 전액 반환';
  if (!p.refund) return p.projectStatus === 'FAILED' ? '환불 처리 중' : null;
  if (p.refund.status === 'DONE') return '환불 완료';
  if (p.refund.status === 'FAILED') return '환불 실패 – 관리자 확인 중';
  return '환불 처리 중';
}

function CodeCell({ value }: { value: string }) {
  const toast = useToast();
  const isUrl = /^https?:\/\//.test(value);
  return (
    <span className="inline-flex items-center gap-2">
      {isUrl ? (
        <a
          href={value}
          target="_blank"
          rel="noreferrer"
          className="text-brand-700 underline"
        >
          {value}
        </a>
      ) : (
        <code className="rounded bg-gray-100 px-2 py-0.5">{value}</code>
      )}
      <button
        type="button"
        aria-label="코드 복사"
        onClick={async () => {
          await navigator.clipboard.writeText(value);
          toast('복사했습니다.');
        }}
        className="text-muted hover:text-ink"
      >
        <Copy size={14} />
      </button>
    </span>
  );
}

function BenefitRow({ b }: { b: MyPledgeBenefit }) {
  return (
    <li className="flex items-center justify-between gap-3 py-2">
      <span
        className={
          b.grantStatus === 'CANCELED' ? 'text-muted line-through' : ''
        }
      >
        {b.name}
      </span>
      <span className="flex items-center gap-3">
        {b.codeUrl && <CodeCell value={b.codeUrl} />}
        {b.grantStatus === 'GRANTED' && (
          <StatusBadge group="deliveryStatus" code={b.deliveryStatus} />
        )}
      </span>
    </li>
  );
}

export function MyPledgeCard({ pledge }: { pledge: MyPledge }) {
  const [open, setOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const { key, renew } = useIdempotencyKey();
  const client = useQueryClient();
  const toast = useToast();
  const refund = refundText(pledge);

  async function cancel() {
    setLoading(true);
    try {
      const r = await cancelPledge(pledge.pledgeId, key);
      renew();
      setOpen(false);
      toast(`${won(r.refundedAmount)}이 반환되었습니다.`);
      await invalidateAfterPledge(client, pledge.projectId);
    } catch (e) {
      // 네트워크 오류·BUSY 는 같은 키로 다시 누를 수 있게 키를 유지한다
      if (e instanceof ApiErrorException && e.code !== 'BUSY' && e.status !== 0)
        renew();
      toast(errorMessage(e));
      if (
        e instanceof ApiErrorException &&
        e.code === 'PLEDGE_NOT_CANCELABLE'
      ) {
        setOpen(false);
        await client.invalidateQueries({ queryKey: ['myPledges'] });
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <Card className="flex gap-5">
      <img
        src={pledge.imageUrl}
        alt=""
        className="h-24 w-40 shrink-0 rounded-lg bg-gray-100 object-cover"
        onError={(e) => (e.currentTarget.style.visibility = 'hidden')}
      />
      <div className="flex-1 space-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <Link
            to={`/projects/${pledge.projectId}`}
            className="font-bold hover:text-brand-700"
          >
            {pledge.projectName}
          </Link>
          <StatusBadge group="pledgeStatus" code={pledge.status} />
          <StatusBadge group="projectStatus" code={pledge.projectStatus} />
          {refund && <Badge className="bg-gray-100">{refund}</Badge>}
        </div>
        <p className="text-sm text-muted">
          <Money value={pledge.amount} /> ·{' '}
          <DateTime value={pledge.pledgedAt} />
        </p>
        {pledge.benefits.length > 0 ? (
          <ul className="divide-y divide-line text-sm">
            {pledge.benefits.map((b) => (
              <BenefitRow key={b.minAmount} b={b} />
            ))}
          </ul>
        ) : (
          <p className="text-sm text-muted">혜택 없는 응원 후원</p>
        )}
      </div>
      {pledge.cancelable && (
        <div className="shrink-0">
          <Button
            variant="secondary"
            onClick={() => setOpen(true)}
            data-testid={`pledge-cancel-${pledge.pledgeId}`}
          >
            후원 취소
          </Button>
        </div>
      )}
      <ConfirmDialog
        open={open}
        title="후원을 취소할까요?"
        loading={loading}
        onClose={() => setOpen(false)}
        onConfirm={cancel}
      >
        전액 {won(pledge.amount)}이 지갑으로 반환되고, 선착순 혜택 자리는
        반납됩니다.
      </ConfirmDialog>
    </Card>
  );
}
