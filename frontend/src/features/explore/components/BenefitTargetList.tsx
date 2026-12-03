import { cn } from '@/shared/lib/cn';
import { Badge } from '@/shared/ui';
import { amountRange, seatLabel, type PreviewBenefit } from '../api';

/**
 * "받게 될 혜택" 목록. 서버 미리보기 결과만 표시한다 (프론트는 계산하지 않음, B.2).
 * highlight: BENEFIT_CHANGED 후 바뀐 항목 강조용 min_amount 목록.
 */
export function BenefitTargetList({
  benefits,
  cheerOnly,
  highlight = [],
}: {
  benefits: PreviewBenefit[];
  cheerOnly: boolean;
  highlight?: number[];
}) {
  const targets = benefits.filter((b) => b.target);
  const soldOutEligible = benefits.filter((b) => b.eligible && b.soldOut);
  return (
    <div className="space-y-2">
      {cheerOnly && (
        <p className="rounded-lg bg-brand-50 px-3 py-2 text-sm text-brand-700">
          혜택 없는 응원 후원입니다. 마음을 담아 응원해 주셔서 고마워요.
        </p>
      )}
      {targets.map((b) => (
        <div
          key={b.minAmount}
          className={cn(
            'flex items-start justify-between gap-3 rounded-lg border border-line px-3 py-2',
            highlight.includes(b.minAmount) && 'border-warn bg-orange-50',
          )}
        >
          <div>
            <p className="font-semibold">{b.name}</p>
            <p className="text-xs text-muted">{amountRange(b)}</p>
          </div>
          <Badge className="bg-brand-100 text-brand-700">{seatLabel(b)}</Badge>
        </div>
      ))}
      {soldOutEligible.map((b) => (
        <div
          key={b.minAmount}
          className="flex items-center justify-between rounded-lg border border-dashed border-line px-3 py-2 text-muted"
        >
          <span className="line-through">{b.name}</span>
          <Badge>마감</Badge>
        </div>
      ))}
    </div>
  );
}
