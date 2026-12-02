import type { ReactNode } from 'react';
import { NavLink } from 'react-router';
import { PublicLayout } from './PublicLayout';
export function AdminLayout({ children }: { children: ReactNode }) {
  return (
    <PublicLayout>
      <div className="grid gap-8 md:grid-cols-[210px_1fr]">
        <aside className="flex flex-col gap-4 rounded-xl border border-line bg-white p-5 text-sm [&_a.active]:font-bold [&_a.active]:text-brand-700">
          <p className="text-xs font-semibold tracking-wide text-muted">
            관리자
          </p>
          <NavLink to="/admin/reviews">프로젝트 심사</NavLink>
          <NavLink to="/admin/operations">마감·환불·정산</NavLink>
          <NavLink to="/admin/integrity">정합성 검증</NavLink>
          <NavLink to="/admin/revenue">플랫폼 수입</NavLink>
        </aside>
        <div className="min-w-0">{children}</div>
      </div>
    </PublicLayout>
  );
}
