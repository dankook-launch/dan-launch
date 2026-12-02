import { won } from '@/shared/lib/format';
export function Money({
  value,
  sign = false,
}: {
  value: number;
  sign?: boolean;
}) {
  return (
    <span
      className={sign ? (value < 0 ? 'text-danger' : 'text-brand-700') : ''}
    >
      {sign && value > 0 ? '+' : ''}
      {won(value)}
    </span>
  );
}
