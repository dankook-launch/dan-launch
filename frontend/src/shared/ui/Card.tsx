import type { HTMLAttributes } from 'react';
import { cn } from '@/shared/lib/cn';
export function Card({ className, ...p }: HTMLAttributes<HTMLElement>) {
  return (
    <section
      {...p}
      className={cn(
        'rounded-2xl border border-line bg-white p-6 shadow-sm',
        className,
      )}
    />
  );
}
