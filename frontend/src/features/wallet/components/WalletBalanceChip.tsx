import { Link } from 'react-router';
import { Wallet } from 'lucide-react';
import { useMe } from '@/shared/auth/useMe';
import { useWallet } from '../api';
export function WalletBalanceChip() {
  const me = useMe();
  const wallet = useWallet();
  if (!me.data) return null;
  return (
    <Link
      className="rounded-full bg-brand-50 px-3 py-1 text-brand-700"
      to="/me/wallet"
    >
      <Wallet className="mr-1 inline h-4 w-4" aria-hidden="true" />
      {wallet.data ? `${wallet.data.balance.toLocaleString('ko-KR')}원` : wallet.isError ? '잔액 조회 실패' : '잔액 조회 중'}
    </Link>
  );
}
