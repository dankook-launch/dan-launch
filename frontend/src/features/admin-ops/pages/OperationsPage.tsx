import { useState } from 'react';
import { Link } from 'react-router';
import {
  Badge,
  Button,
  DateTime,
  EmptyState,
  ErrorBox,
  Money,
  Pagination,
  Spinner,
  StatusBadge,
  Table,
} from '@/shared/ui';
import { useOperations } from '../api';
export default function OperationsPage() {
  const [page, setPage] = useState(0);
  const query = useOperations(page);
  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-4">
        <div>
          <h1>마감·환불·정산 운영</h1>
          <p className="mt-2 text-muted">
            모집 결과와 환불·정산 진행 상태를 확인하세요.
          </p>
        </div>
        <Button
          variant="secondary"
          disabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          새로고침
        </Button>
      </div>
      {query.isPending ? (
        <Spinner />
      ) : query.isError ? (
        <ErrorBox error={query.error} onRetry={() => void query.refetch()} />
      ) : (
        <>
          {query.data.content.length === 0 ? (
            <EmptyState title="판정된 프로젝트가 없습니다" />
          ) : (
            <Table>
              <thead>
                <tr>
                  <th>프로젝트</th>
                  <th>판정 일시</th>
                  <th>목표 / 확정 금액</th>
                  <th>결과</th>
                  <th>환불</th>
                  <th>정산</th>
                </tr>
              </thead>
              <tbody>
                {query.data.content.map((p) => (
                  <tr
                    key={p.projectId}
                    data-testid={`operation-${p.projectId}`}
                  >
                    <td>
                      <Link
                        className="font-semibold text-brand-700 underline underline-offset-4"
                        to={`/admin/operations/projects/${p.projectId}`}
                      >
                        {p.name}
                      </Link>
                    </td>
                    <td>{p.judgedAt && <DateTime value={p.judgedAt} />}</td>
                    <td>
                      <Money value={p.goalAmount} />
                      <br />
                      <span className="font-semibold">
                        <Money value={p.confirmedAmount ?? 0} />
                      </span>
                    </td>
                    <td>
                      <StatusBadge group="projectStatus" code={p.status} />
                    </td>
                    <td>
                      <div className="flex flex-wrap gap-1">
                        <Badge>대기 {p.refund.pending}</Badge>
                        <Badge>완료 {p.refund.done}</Badge>
                        <Badge
                          className={
                            p.refund.failed > 0 ? 'bg-red-50 text-danger' : ''
                          }
                        >
                          실패 {p.refund.failed}
                        </Badge>
                      </div>
                    </td>
                    <td>
                      {p.settlementStatus ? (
                        <StatusBadge
                          group="settlementStatus"
                          code={p.settlementStatus}
                        />
                      ) : (
                        '해당 없음'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination
            page={page}
            totalPages={query.data.totalPages}
            onChange={setPage}
          />
        </>
      )}
    </div>
  );
}
