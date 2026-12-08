import { DateTime, StatusBadge, Table } from '@/shared/ui';
import type { Review } from './api';
export function ReviewHistory({ reviews }: { reviews: Review[] }) {
  return reviews.length === 0 ? (
    <p className="text-muted">아직 심사 이력이 없습니다.</p>
  ) : (
    <Table>
      <thead>
        <tr>
          <th>차수</th>
          <th>요청자 / 요청일</th>
          <th>결정 / 심사자</th>
          <th>사유</th>
          <th>결정일</th>
        </tr>
      </thead>
      <tbody>
        {reviews.map((r) => (
          <tr key={r.round}>
            <td>{r.round}</td>
            <td>
              {r.requestedByName}
              <br />
              <DateTime value={r.requestedAt} />
            </td>
            <td>
              <StatusBadge group="decision" code={r.decision} />
              <p>{r.reviewerName}</p>
            </td>
            <td>{r.reason ?? '—'}</td>
            <td>
              {r.decidedAt ? <DateTime value={r.decidedAt} /> : '대기 중'}
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  );
}
