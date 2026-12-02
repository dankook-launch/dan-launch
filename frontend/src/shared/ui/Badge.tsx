import type { ReactNode } from 'react';
import { cn } from '@/shared/lib/cn';
export function Badge({
  children,
  className,
}: {
  children: ReactNode;
  className?: string;
}) {
  return (
    <span
      className={cn(
        'inline-flex rounded-full bg-gray-100 px-3 py-1 text-xs font-semibold',
        className,
      )}
    >
      {children}
    </span>
  );
}
