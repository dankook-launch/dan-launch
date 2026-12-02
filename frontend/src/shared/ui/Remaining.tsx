import { remaining } from '@/shared/lib/format';
export function Remaining({ end }: { end: string }) {
  return <span>{remaining(end)}</span>;
}
