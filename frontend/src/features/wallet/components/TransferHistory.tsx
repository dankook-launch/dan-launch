import { useState } from 'react';
import dayjs from 'dayjs';
import { label } from '@/shared/lib/format';
import { Card, Field, Input, Select, Table, Money, DateTime, Pagination, EmptyState, Spinner, ErrorBox, Badge } from '@/shared/ui';
import { useTransfers } from '../api';

export function TransferHistory() {
  const today = dayjs().tz('Asia/Seoul');
  const [filter, setFilter] = useState({ type: '', from: today.subtract(89, 'day').format('YYYY-MM-DD'), to: today.format('YYYY-MM-DD'), page: 0, size: 20 });
  const query = useTransfers(filter);
  const update = (field: 'type' | 'from' | 'to', value: string) => setFilter({ ...filter, [field]: value, page: 0 });
  return <Card className="space-y-4">
    <h2>거래 내역</h2>
    <div className="grid gap-4 md:grid-cols-3">
      <Field htmlFor="transfer-type" label="거래 유형"><Select id="transfer-type" value={filter.type} onChange={(e) => update('type', e.target.value)}><option value="">전체</option>{['CHARGE', 'PLEDGE', 'REG_FEE', 'REFUND', 'PAYOUT'].map((t) => <option key={t} value={t}>{label('transferType', t)}</option>)}</Select></Field>
      <Field htmlFor="transfer-from" label="거래 시작일"><Input id="transfer-from" type="date" value={filter.from} onChange={(e) => update('from', e.target.value)} /></Field>
      <Field htmlFor="transfer-to" label="거래 종료일"><Input id="transfer-to" type="date" value={filter.to} onChange={(e) => update('to', e.target.value)} /></Field>
    </div>
    {query.isPending ? <Spinner /> : query.isError ? <ErrorBox error={query.error} onRetry={() => void query.refetch()} /> : query.data.content.length === 0 ? <EmptyState title="거래 내역이 없습니다" /> : <>
      <Table><thead><tr><th>일시</th><th>유형</th><th>관련 프로젝트</th><th>증감액</th><th>처리 후 잔액</th></tr></thead><tbody>{query.data.content.map((t) => <tr key={t.transferId} data-testid="transfer-row"><td><DateTime value={t.occurredAt} /></td><td><Badge>{label('transferType', t.type)}</Badge></td><td>{t.projectName ?? '—'}</td><td><Money value={t.delta} sign /></td><td><Money value={t.balanceAfter} /></td></tr>)}</tbody></Table>
      <Pagination page={filter.page} totalPages={query.data.totalPages} onChange={(page) => setFilter({ ...filter, page })} />
    </>}
  </Card>;
}
