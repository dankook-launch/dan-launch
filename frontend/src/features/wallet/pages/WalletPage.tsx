import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useIdempotencyKey } from '@/shared/api/idempotency';
import { ApiErrorException } from '@/shared/api/types';
import { Button, Card, Field, Input, ErrorBox, Spinner } from '@/shared/ui';
import { useToast } from '@/shared/ui/toastContext';
import { chargeWallet, useWallet, walletKeys } from '../api';
import { TransferHistory } from '../components/TransferHistory';

export default function WalletPage() {
  const [params] = useSearchParams();
  const [amount, setAmount] = useState(params.get('charge') ?? '10000');
  const [retry, setRetry] = useState<{ amount: number; key: string } | null>(null);
  const wallet = useWallet();
  const keys = useIdempotencyKey();
  const client = useQueryClient();
  const toast = useToast();
  const charge = useMutation({
    mutationFn: (attempt: { amount: number; key: string }) => chargeWallet(attempt.amount, attempt.key),
    onSuccess: (result) => {
      toast(result.replay ? '이미 처리된 요청입니다' : `${result.amount.toLocaleString('ko-KR')}원 충전 완료`);
      keys.renew(); setRetry(null);
      void client.invalidateQueries({ queryKey: walletKeys.all });
    },
    onError: (error, attempt) => {
      if (error instanceof ApiErrorException && (error.status === 0 || error.status >= 500)) setRetry(attempt);
      else { setRetry(null); keys.renew(); }
    },
  });
  const valid = /^\d+$/.test(amount) && Number.isSafeInteger(Number(amount)) && Number(amount) >= 1000 && Number(amount) <= 500000;
  const frozen = charge.isPending || retry !== null;
  return <div className="space-y-6">
    <h1 className="text-2xl font-bold">내 지갑</h1>
    <Card className="text-white" style={{ backgroundColor: 'var(--color-brand-700)' }}>
      <h2>사용 가능한 잔액</h2>
      {wallet.isPending ? <Spinner /> : wallet.isError ? <ErrorBox error={wallet.error} onRetry={() => void wallet.refetch()} /> : <p data-testid="wallet-balance" className="my-3 text-4xl font-bold">{wallet.data.balance.toLocaleString('ko-KR')}원</p>}
      <p>가상 잔액입니다. 충전 취소·출금은 지원하지 않습니다</p>
    </Card>
    <Card>
      <h2 className="mb-4 text-xl font-bold">잔액 충전</h2>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); if (valid && !frozen) charge.mutate({ amount: Number(amount), key: keys.key }); }}>
        <div className="flex flex-wrap gap-2">{[10000, 30000, 50000, 100000].map((n) => <Button key={n} variant="secondary" disabled={frozen} onClick={() => setAmount(String(n))}>{n.toLocaleString('ko-KR')}원</Button>)}</div>
        <Field htmlFor="charge-amount" label="충전 금액 (원)" error={valid ? undefined : '1,000원 이상 500,000원 이하의 정수를 입력해 주세요.'}>
          <Input id="charge-amount" inputMode="numeric" value={amount} disabled={frozen} onChange={(e) => setAmount(e.target.value)} aria-invalid={!valid} />
        </Field>
        <Button type="submit" data-testid="wallet-charge-button" loading={charge.isPending} disabled={!valid || retry !== null}>충전하기</Button>
      </form>
      {charge.isError && <div className="mt-4"><ErrorBox error={charge.error} onRetry={retry ? () => charge.mutate(retry) : undefined} /></div>}
      {retry && <p className="mt-2 text-sm text-muted">처리 결과를 확인하지 못했습니다. 다시 시도하면 같은 요청으로 확인합니다.</p>}
    </Card>
    <TransferHistory />
  </div>;
}
