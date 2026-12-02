import { dt } from '@/shared/lib/format';
export function DateTime({ value }: { value: string }) {
  return <time dateTime={value}>{dt(value)}</time>;
}
