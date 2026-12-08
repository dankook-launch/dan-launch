import type { ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { useMe, fetchMe } from '@/shared/auth/useMe';
import { resetSession } from '@/shared/auth/resetSession';
import { api } from '@/shared/api/client';
import { Button, useToast } from '@/shared/ui';
import { errorMessage } from '@/shared/api/errors';
import { WalletBalanceChip } from '@/features/wallet';
export function PublicLayout({ children }: { children: ReactNode }) {
  const me = useMe();
  const navigate = useNavigate();
  const client = useQueryClient();
  const toast = useToast();
  async function logout() {
    try {
      await api.post('/auth/logout');
      await resetSession(client, null);
      await fetchMe(); // Refresh the CSRF cookie cleared by logout.
      navigate('/projects', { replace: true });
    } catch (error) {
      toast(errorMessage(error));
    }
  }
  return (
    <>
      <header className="sticky top-0 z-20 border-b border-line bg-white/90 backdrop-blur">
        <div className="mx-auto flex min-h-20 max-w-7xl flex-wrap items-center justify-between gap-5 px-8 py-4">
          <Link
            to="/projects"
            className="text-lg font-extrabold tracking-tight text-brand-700"
          >
            DANKOOK LAUNCH<span className="ml-1 text-brand-500">↗</span>
          </Link>
          <nav
            aria-label="주 메뉴"
            className="flex flex-wrap items-center gap-6 text-sm font-medium"
          >
            <Link to="/projects">프로젝트 탐색</Link>
            <Link to="/me/pledges">내 후원</Link>
            <Link to="/me/wallet">지갑</Link>
            <Link to="/teams">내 팀</Link>
            {me.data?.role === 'ADMIN' && (
              <Link to="/admin/reviews">관리자</Link>
            )}
          </nav>
          <div className="flex items-center gap-3 text-sm">
            {me.data ? (
              <>
                <WalletBalanceChip />
                <span>{me.data.name} 님</span>
                <Button variant="ghost" onClick={() => void logout()}>
                  로그아웃
                </Button>
              </>
            ) : (
              <>
                <Link to="/login">로그인</Link>
                <Link
                  to="/signup"
                  className="rounded-lg bg-brand-700 px-4 py-2.5 font-semibold text-white"
                >
                  회원가입
                </Link>
              </>
            )}
          </div>
        </div>
      </header>
      <main className="mx-auto min-h-[75vh] max-w-[1200px] px-6 py-10">
        {children}
      </main>
      <footer className="border-t border-line px-6 py-8 text-center text-xs text-muted">
        단국대학교 학생 프로젝트 · 가상 잔액을 사용하는 학습용 펀딩 서비스
      </footer>
    </>
  );
}
