import type { SelectHTMLAttributes } from 'react';
import { cn } from '@/shared/lib/cn';
export function Select({
  className,
  ...props
}: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <select
      {...props}
      className={cn(
        'w-full rounded-lg border border-line bg-white px-3 py-2.5 disabled:bg-gray-100 aria-invalid:border-danger',
        className,
      )}
    />
  );
}
