import { useState } from 'react';
import dayjs from 'dayjs';
import { label, won } from '@/shared/lib/format';
import { Button, Card, Field, Input, Select, Table, Money, DateTime, Pagination, EmptyState, Spinner, ErrorBox } from '@/shared/ui';
import { useRevenue } from '../api';

export default function RevenuePage() {
  const today = dayjs().tz('Asia/Seoul');
  const [filter, setFilter] = useState({ from: today.startOf('month').format('YYYY-MM-DD'), to: today.format('YYYY-MM-DD'), type: '', page: 0, size: 20 });
  const query = useRevenue(filter);
  const update = (field: 'type' | 'from' | 'to', value: string) => setFilter({ ...filter, [field]: value, page: 0 });
  function quick(period: 'month' | 'previous' | 'year') {
    const start = period === 'previous' ? today.subtract(1, 'month').startOf('month') : today.startOf(period === 'year' ? 'year' : 'month');
    const end = period === 'previous' ? start.endOf('month') : today;
    setFilter({ ...filter, from: start.format('YYYY-MM-DD'), to: end.format('YYYY-MM-DD'), page: 0 });
  }
  return <div className="space-y-6">
    <h1>플랫폼 수입</h1>
    <Card className="space-y-4">
      <div className="flex gap-2"><Button variant="secondary" onClick={() => quick('month')}>이번 달</Button><Button variant="secondary" onClick={() => quick('previous')}>지난 달</Button><Button variant="secondary" onClick={() => quick('year')}>올해</Button></div>
      <div className="grid gap-4 md:grid-cols-3">
        <Field htmlFor="revenue-from" label="수입 시작일"><Input id="revenue-from" type="date" value={filter.from} onChange={(e) => update('from', e.target.value)} /></Field>
        <Field htmlFor="revenue-to" label="수입 종료일"><Input id="revenue-to" type="date" value={filter.to} onChange={(e) => update('to', e.target.value)} /></Field>
        <Field htmlFor="revenue-type" label="수입 유형"><Select id="revenue-type" value={filter.type} onChange={(e) => update('type', e.target.value)}><option value="">전체</option>{['REG_FEE', 'REFUND', 'FEE'].map((t) => <option key={t} value={t}>{label('transferType', t)}</option>)}</Select></Field>
      </div>
    </Card>
    {query.isPending ? <Spinner /> : query.isError ? <ErrorBox error={query.error} onRetry={() => void query.refetch()} /> : <>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">{[['등록비', query.data.regFee], ['등록비 반환', -query.data.regFeeRefund], ['성공 수수료', query.data.successFee], ['기간 순수입', query.data.net]].map(([title, amount]) => <Card key={title}><h2>{title}</h2><p className="mt-3 text-2xl font-bold"><Money value={Number(amount) || 0} /></p></Card>)}</div>
      <p data-testid="revenue-consistency" role="status" className={query.data.consistent ? 'text-brand-700' : 'text-danger'}>누적 순수입 {won(query.data.allTimeNet)} = 플랫폼 지갑 잔액 {won(query.data.platformBalance)} → {query.data.consistent ? '일치' : '불일치'}</p>
      {query.data.items.content.length === 0 ? <EmptyState title="수입 내역이 없습니다" /> : <><Table><thead><tr><th>일시</th><th>유형</th><th>금액</th><th>프로젝트</th></tr></thead><tbody>{query.data.items.content.map((t) => <tr key={t.transferId}><td><DateTime value={t.occurredAt} /></td><td>{label('transferType', t.type)}</td><td><Money value={t.type === 'REFUND' ? -t.amount : t.amount} sign /></td><td>{t.projectName ?? '—'}</td></tr>)}</tbody></Table><Pagination page={filter.page} totalPages={query.data.items.totalPages} onChange={(page) => setFilter({ ...filter, page })} /></>}
    </>}
  </div>;
}
