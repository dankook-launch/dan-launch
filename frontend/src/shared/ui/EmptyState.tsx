import type { ReactNode } from 'react';
export function EmptyState({
  title = '아직 내역이 없습니다',
  description,
  children,
}: {
  title?: string;
  description?: string;
  children?: ReactNode;
}) {
  return (
    <div className="rounded-xl border border-dashed border-line bg-white px-8 py-16 text-center">
      <h2>{title}</h2>
      {description && <p className="my-3 text-muted">{description}</p>}
      {children}
    </div>
  );
}
