import { label } from '@/shared/lib/format';
import { Badge } from './Badge';
export function StatusBadge({
  group,
  code,
}: {
  group: string;
  code: string | null;
}) {
  const green =
    [
      'ONGOING',
      'SUCCEEDED',
      'RELEASED',
      'PAID',
      'DONE',
      'SENT',
      'DIRECT_DONE',
    ].includes(code ?? '') ||
    (group === 'decision' && code === 'APPROVED');
  return (
    <Badge
      className={
        green
          ? 'bg-brand-100 text-brand-700'
          : ['REJECTED', 'FAILED'].includes(code ?? '')
            ? 'bg-red-50 text-danger'
            : ['REVISION', 'PARTIAL_FAIL'].includes(code ?? '')
              ? 'bg-orange-50 text-warn'
              : 'bg-blue-50 text-info'
      }
    >
      {label(group, code)}
    </Badge>
  );
}
