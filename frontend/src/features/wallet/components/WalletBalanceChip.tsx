import { Link } from 'react-router';
/** C replaces this placeholder with useWallet; never display a fabricated balance. */
export function WalletBalanceChip() {
  return (
    <Link
      className="rounded-full bg-brand-50 px-3 py-1 text-brand-700"
      to="/me/wallet"
    >
      지갑 준비 중
    </Link>
  );
}
