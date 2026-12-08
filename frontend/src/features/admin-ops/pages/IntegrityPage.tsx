import { Button, Card, ErrorBox, Spinner, Table } from '@/shared/ui';
import { useIntegrity } from '../api';

export default function IntegrityPage() {
  const query = useIntegrity();
  if (query.isPending) return <Spinner />;
  if (query.isError)
    return (
      <ErrorBox error={query.error} onRetry={() => void query.refetch()} />
    );
  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-4">
        <h1>정합성 검증</h1>
        <Button
          disabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          {query.isFetching ? '검사 중…' : '다시 검사'}
        </Button>
      </div>
      <p className="text-muted">
        지갑·후원·정산 기록의 일치 여부를 확인합니다. 불일치가 있으면 해당
        기록을 확인해 주세요.
      </p>
      <div className="grid gap-4 lg:grid-cols-2">
        {query.data.map((check) => {
          const columns = [
            ...new Set(check.violations.flatMap((row) => Object.keys(row))),
          ];
          return (
            <Card
              key={check.code}
              data-testid={`integrity-${check.code}`}
              className="min-w-0 space-y-4"
            >
              <h2>
                {check.code} · {check.title}
              </h2>
              <p
                role="status"
                className={
                  check.ok
                    ? 'font-semibold text-green-700'
                    : 'font-semibold text-danger'
                }
              >
                {check.ok
                  ? '정상 (0건)'
                  : `불일치 ${check.violations.length}건`}
              </p>
              {!check.ok && (
                <Table>
                  <thead>
                    <tr>
                      {columns.map((column) => (
                        <th key={column}>{column}</th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {check.violations.map((row, index) => (
                      <tr key={index}>
                        {columns.map((column) => (
                          <td key={column}>
                            {row[column] == null ? '—' : String(row[column])}
                          </td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </Table>
              )}
            </Card>
          );
        })}
      </div>
    </div>
  );
}
