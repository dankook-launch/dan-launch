import { useState } from 'react';
import { useNavigate } from 'react-router';
import { useMe } from '@/shared/auth/useMe';
import { Button, Input, Spinner } from '@/shared/ui';
import { useBenefitPreview } from '../api';
import { useDebounced } from '../useDebounced';
import { BenefitTargetList } from './BenefitTargetList';

const QUICK = [5000, 10000, 20000];

/** 상세 화면 오른쪽 카드의 금액 입력 + 받을 혜택 미리보기 (B.5.2) */
export function PledgeBox({ projectId }: { projectId: number }) {
  const [text, setText] = useState('');
  const amount = Number(text.replace(/[^0-9]/g, '')) || 0;
  const debounced = useDebounced(amount, 300);
  const preview = useBenefitPreview(projectId, debounced, debounced > 0);
  const { data: me } = useMe();
  const navigate = useNavigate();
  const valid = amount >= 1000;

  function start() {
    const target = `/projects/${projectId}/pledge?amount=${amount}`;
    if (!me) navigate(`/login?next=${encodeURIComponent(target)}`);
    else navigate(target);
  }

  return (
    <div className="space-y-3">
      <label htmlFor="pledge-amount" className="block text-sm font-semibold">
        후원 금액
      </label>
      <div className="relative">
        <Input
          id="pledge-amount"
          inputMode="numeric"
          placeholder="1,000원 이상"
          data-testid="pledge-amount-input"
          value={amount ? amount.toLocaleString('ko-KR') : text}
          onChange={(e) => setText(e.target.value)}
          className="pr-8 text-right text-lg font-semibold"
        />
        <span className="absolute top-1/2 right-3 -translate-y-1/2 text-muted">
          원
        </span>
      </div>
      <div className="flex gap-2">
        {QUICK.map((q) => (
          <button
            key={q}
            type="button"
            onClick={() => setText(String(amount + q))}
            className="flex-1 rounded-lg border border-line py-1.5 text-sm hover:bg-brand-50"
          >
            +{q.toLocaleString('ko-KR')}
          </button>
        ))}
      </div>
      {amount > 0 && amount < 1000 && (
        <p className="text-sm text-danger">
          후원은 1,000원 이상부터 가능합니다.
        </p>
      )}
      {debounced > 0 && (
        <div>
          <p className="mb-2 text-sm font-semibold">받게 될 혜택</p>
          {preview.data ? (
            <BenefitTargetList
              benefits={preview.data.benefits}
              cheerOnly={preview.data.cheerOnly}
            />
          ) : preview.isPending ? (
            <Spinner />
          ) : null}
        </div>
      )}
      <Button
        className="w-full"
        disabled={!valid}
        onClick={start}
        data-testid="pledge-start-button"
      >
        후원하기
      </Button>
    </div>
  );
}
