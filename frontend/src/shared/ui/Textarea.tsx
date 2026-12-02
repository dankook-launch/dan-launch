import type { TextareaHTMLAttributes } from 'react';
import { cn } from '@/shared/lib/cn';
export function Textarea({
  className,
  ...props
}: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return (
    <textarea
      {...props}
      className={cn(
        'w-full rounded-lg border border-line bg-white px-3 py-2.5 disabled:bg-gray-100 aria-invalid:border-danger',
        className,
      )}
    />
  );
}
