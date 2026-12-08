import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { api } from '@/shared/api/client';
import { ApiErrorException } from '@/shared/api/types';
import { useMe } from '@/shared/auth/useMe';
import { Button, Card, ConfirmDialog, ErrorBox, Textarea } from '@/shared/ui';

type Pending = { key: string; minAmount: number; codes: string[] };
type Result = { assigned: number; skipped: number; leftoverCodes: number };
export function BulkCodeForm(props: { projectId: number; minAmount: number }) {
  const me = useMe();
  return me.data ? (
    <Form
      key={`${me.data.memberId}:${props.projectId}:${props.minAmount}`}
      {...props}
      memberId={me.data.memberId}
    />
  ) : null;
}
function Form({
  projectId,
  minAmount,
  memberId,
}: {
  projectId: number;
  minAmount: number;
  memberId: number;
}) {
  // Same-tab refresh recovery; no permanent localStorage. Each account/project/group is isolated.
  const slot = `reward-bulk:v1:${memberId}:${projectId}:${minAmount}`;
  const [pending, setPending] = useState<Pending | null>(() => {
    try {
      const value = JSON.parse(
        sessionStorage.getItem(slot) ?? 'null',
      ) as Pending | null;
      if (
        value &&
        typeof value.key === 'string' &&
        /^[A-Za-z0-9-]{1,64}$/.test(value.key) &&
        value.minAmount === minAmount &&
        Array.isArray(value.codes) &&
        value.codes.length > 0 &&
        value.codes.length <= 1000 &&
        value.codes.every(
          (c) =>
            typeof c === 'string' && c.trim().length > 0 && c.length <= 500,
        )
      )
        return value;
    } catch {
      /* Invalid/blocked storage cannot be used for recovery. New writes must persist first. */
    }
    return null;
  });
  const [text, setText] = useState('');
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [terminal, setTerminal] = useState(false);
  const client = useQueryClient();

  async function send(job: Pending) {
    setBusy(true);
    setError(null);
    try {
      const { data } = await api.post<Result>(
        `/manage/projects/${projectId}/rewards/bulk`,
        { minAmount: job.minAmount, codes: job.codes },
        { headers: { 'Idempotency-Key': job.key } },
      );
      setResult(data);
      setTerminal(true);
      setText('');
      sessionStorage.removeItem(slot);
      setPending(null);
    } catch (e) {
      setError(e);
      if (
        e instanceof ApiErrorException &&
        e.status >= 400 &&
        e.status < 500 &&
        ![408, 429].includes(e.status) &&
        e.code !== 'REQUEST_IN_PROGRESS'
      ) {
        // An explicit new operation is required after a definite failure.
        setTerminal(true);
        setText('');
        sessionStorage.removeItem(slot);
        setPending(null);
      }
    } finally {
      setBusy(false);
      void client.invalidateQueries({ queryKey: ['rewards', projectId] });
    }
  }
  function start() {
    setConfirm(false);
    const codes = text.split(/\r?\n/);
    if (codes.at(-1) === '') codes.pop(); // a terminal newline is not an extra code
    if (
      !codes.length ||
      codes.length > 1000 ||
      codes.some((c) => !c.trim() || c.length > 500)
    ) {
      setError(
        new Error(
          '빈 줄 없이 코드 1~1,000개를 입력하세요. 각 코드는 500자 이하여야 합니다.',
        ),
      );
      return;
    }
    const job: Pending = { key: crypto.randomUUID(), minAmount, codes };
    try {
      sessionStorage.setItem(slot, JSON.stringify(job));
    } catch {
      setError(
        new Error(
          '재시도 정보를 보관할 수 없어 전송하지 않았습니다. 브라우저 저장 공간 설정을 확인해 주세요.',
        ),
      );
      return;
    }
    setPending(job);
    setText('');
    void send(job);
  }
  return (
    <Card className="space-y-3">
      <h3>코드 일괄 배정</h3>
      <p className="text-sm text-muted">
        한 줄에 코드 하나를 입력하세요. 후원 시각·번호 순으로 미지급자에게
        배정하며 기존 지급은 건너뜁니다. 같은 코드도 여러 줄에 입력할 수
        있습니다.
      </p>
      {error != null && <ErrorBox error={error} />}
      {result && (
        <p role="status" data-testid="reward-bulk-result">
          배정 {result.assigned}건 · 기존 지급 {result.skipped}건 · 남은 코드{' '}
          {result.leftoverCodes}개
        </p>
      )}
      {pending && !terminal && (
        <>
          <p role="status">
            전송 결과 확인이 필요합니다. 같은 입력으로 재시도하면 중복 배정되지
            않습니다. 새로고침 후에도 이 탭에서 재시도할 수 있습니다.
          </p>
          <Button
            disabled={busy}
            onClick={() => void send(pending)}
            data-testid="reward-bulk-retry"
          >
            {busy ? '처리 중' : '같은 요청 다시 확인'}
          </Button>
        </>
      )}
      {!pending && !terminal && (
        <>
          <label htmlFor="reward-bulk-codes">배정할 코드 (한 줄에 하나)</label>
          <Textarea
            id="reward-bulk-codes"
            value={text}
            onChange={(e) => setText(e.target.value)}
            rows={5}
          />
          <Button
            disabled={busy || !text}
            onClick={() => setConfirm(true)}
            data-testid="reward-bulk-submit"
          >
            코드 일괄 배정
          </Button>
        </>
      )}
      {terminal && (
        <Button
          onClick={() => {
            setTerminal(false);
            setResult(null);
            setError(null);
          }}
          data-testid="reward-bulk-new"
        >
          새 배정 작업
        </Button>
      )}
      <p className="text-xs text-muted">
        응답이 불확실할 때는 새 탭에서 다시 입력하지 말고 같은 요청을
        확인하세요. 재시도용 코드는 이 탭에 임시 보관되며 확정 결과 수신 시
        삭제됩니다.
      </p>
      <ConfirmDialog
        open={confirm}
        onClose={() => setConfirm(false)}
        onConfirm={start}
        title="코드를 일괄 배정할까요?"
      >
        미지급 대상에게 입력 순서대로 배정하고 모의 이메일을 발송합니다.
      </ConfirmDialog>
    </Card>
  );
}
