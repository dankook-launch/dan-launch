import { useEffect, useState } from 'react';
import { useFieldArray, useForm, useWatch } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useQueryClient } from '@tanstack/react-query';
import { Plus, Trash2 } from 'lucide-react';
import { ApiErrorException } from '@/shared/api/types';
import { label } from '@/shared/lib/format';
import {
  Button,
  Card,
  ErrorBox,
  Input,
  Spinner,
  Textarea,
  useToast,
} from '@/shared/ui';
import { amountRange, seatLabel } from '@/features/explore';
import {
  benefitKeys,
  saveBenefits,
  useManagedBenefits,
  type ManagedBenefit,
} from '../api';

const MAX_ROWS = 10;

// 서버 규칙(B.3.1)과 같게. 최종 판정은 서버.
const row = z.object({
  minAmount: z
    .number({ error: '최소 금액을 입력해 주세요.' })
    .int('정수로 입력해 주세요.')
    .min(1000, '최소 금액은 1,000원 이상입니다.'),
  name: z
    .string()
    .trim()
    .min(1, '혜택 이름을 입력해 주세요.')
    .max(50, '50자 이하로 입력해 주세요.'),
  description: z
    .string()
    .trim()
    .min(1, '혜택 내용을 입력해 주세요.')
    .max(1000, '1,000자 이하로 입력해 주세요.'),
  unlimited: z.boolean(),
  capacity: z.number().int().min(1, '1명 이상').nullable(),
});

const schema = z
  .object({
    rows: z.array(row).max(MAX_ROWS, `혜택 그룹은 최대 ${MAX_ROWS}개입니다.`),
  })
  .superRefine((v, ctx) => {
    const seen = new Map<number, number>();
    v.rows.forEach((r, i) => {
      if (seen.has(r.minAmount))
        ctx.addIssue({
          code: 'custom',
          path: ['rows', i, 'minAmount'],
          message: '같은 최소 금액의 혜택 그룹이 있습니다.',
        });
      seen.set(r.minAmount, i);
      if (!r.unlimited && r.capacity == null)
        ctx.addIssue({
          code: 'custom',
          path: ['rows', i, 'capacity'],
          message: '인원을 입력하거나 무제한을 선택해 주세요.',
        });
    });
  });

type Form = z.infer<typeof schema>;

function toForm(rows: ManagedBenefit[]): Form {
  return {
    rows: rows.map((b) => ({
      minAmount: b.minAmount,
      name: b.name,
      description: b.description,
      unlimited: b.capacity == null,
      capacity: b.capacity,
    })),
  };
}

/** 금액 구간 미리보기: 행들을 최소 금액순으로 정렬했을 때의 상한 */
function rangeOf(rows: Form['rows'], i: number) {
  const min = rows[i]?.minAmount;
  if (!Number.isFinite(min)) return '';
  const higher = rows
    .map((r) => r.minAmount)
    .filter((m) => Number.isFinite(m) && m > min)
    .sort((a, b) => a - b);
  return amountRange({
    minAmount: min,
    maxAmount: higher.length ? higher[0] - 1 : null,
  });
}

function ReadOnly({ benefits }: { benefits: ManagedBenefit[] }) {
  return (
    <div className="space-y-3">
      <p className="rounded-lg bg-gray-50 p-3 text-sm text-muted">
        승인 후에는 혜택 그룹을 수정할 수 없습니다.
      </p>
      <table className="w-full text-left text-sm">
        <thead className="border-b border-line text-muted">
          <tr>
            <th className="py-2">혜택</th>
            <th>금액 구간</th>
            <th className="text-right">남은 자리</th>
          </tr>
        </thead>
        <tbody>
          {benefits.map((b, i) => (
            <tr key={b.minAmount} className="border-b border-line align-top">
              <td className="py-3">
                <p className="font-semibold">{b.name}</p>
                <p className="whitespace-pre-wrap text-muted">
                  {b.description}
                </p>
              </td>
              <td className="py-3">
                {amountRange({
                  minAmount: b.minAmount,
                  maxAmount: benefits[i + 1]
                    ? benefits[i + 1].minAmount - 1
                    : null,
                })}
              </td>
              <td className="py-3 text-right">
                {seatLabel({
                  ...b,
                  soldOut: b.capacity != null && b.remaining === 0,
                })}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/**
 * B.5.6 혜택 그룹 편집기. A 의 프로젝트 편집 화면 "혜택 그룹" 탭에서
 * `<BenefitEditor projectId={...} />` 로 쓴다 (features/benefit/index.ts export).
 */
export function BenefitEditor({ projectId }: { projectId: number }) {
  const { data, isPending, error, refetch } = useManagedBenefits(projectId);
  const client = useQueryClient();
  const toast = useToast();
  const [saveError, setSaveError] = useState<unknown>();
  const {
    register,
    control,
    handleSubmit,
    reset,
    setError,
    formState: { errors, isSubmitting, isDirty },
  } = useForm<Form>({
    resolver: zodResolver(schema),
    defaultValues: { rows: [] },
  });
  const { fields, append, remove } = useFieldArray({ control, name: 'rows' });
  const rows = useWatch({ control, name: 'rows' });

  useEffect(() => {
    if (data) reset(toForm(data.benefits));
  }, [data, reset]);

  async function submit(values: Form) {
    setSaveError(undefined);
    try {
      const saved = await saveBenefits(
        projectId,
        values.rows.map((r) => ({
          minAmount: r.minAmount,
          name: r.name.trim(),
          description: r.description.trim(),
          capacity: r.unlimited ? null : r.capacity,
        })),
      );
      client.setQueryData(benefitKeys.manage(projectId), saved);
      reset(toForm(saved.benefits));
      await client.invalidateQueries({
        queryKey: ['projectManage', projectId],
      });
      toast('혜택 그룹을 저장했습니다.');
    } catch (e) {
      if (e instanceof ApiErrorException) {
        for (const [field, message] of Object.entries(e.fieldErrors)) {
          // 서버 필드 이름 benefits[0].minAmount → 폼 rows.0.minAmount
          const m = /^benefits\[(\d+)\]\.(\w+)$/.exec(field);
          if (m)
            setError(
              `rows.${Number(m[1])}.${m[2]}` as `rows.${number}.minAmount`,
              { message },
            );
        }
        const reason = e.details.reason;
        setSaveError(typeof reason === 'string' ? new Error(reason) : e);
      } else setSaveError(e);
    }
  }

  if (isPending) return <Spinner />;
  if (error) return <ErrorBox error={error} onRetry={() => refetch()} />;

  return (
    <Card className="space-y-5">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-bold">혜택 그룹</h2>
        <p className="text-sm text-muted">
          지급 방식 <b className="text-ink">{label('policy', data.policy)}</b>{' '}
          (변경은 기본 정보 탭)
        </p>
      </div>

      {!data.editable ? (
        <ReadOnly benefits={data.benefits} />
      ) : (
        <form onSubmit={handleSubmit(submit)} className="space-y-4">
          {saveError !== undefined && <ErrorBox error={saveError} />}
          {fields.length === 0 && (
            <p className="rounded-lg border border-dashed border-line p-6 text-center text-muted">
              혜택 그룹이 없습니다. 심사 요청 전에 1개 이상 추가해 주세요.
            </p>
          )}
          {fields.map((f, i) => {
            const e = errors.rows?.[i];
            const unlimited = rows?.[i]?.unlimited;
            return (
              <div
                key={f.id}
                className="grid grid-cols-[160px_1fr_160px_auto] gap-3 rounded-xl border border-line p-4"
              >
                <div>
                  <label
                    className="text-xs font-semibold text-muted"
                    htmlFor={`min-${i}`}
                  >
                    최소 금액(원)
                  </label>
                  <Input
                    id={`min-${i}`}
                    type="number"
                    step={1000}
                    aria-invalid={!!e?.minAmount}
                    {...register(`rows.${i}.minAmount`, {
                      valueAsNumber: true,
                    })}
                  />
                  <p className="mt-1 text-xs text-muted">
                    {rangeOf(rows ?? [], i)}
                  </p>
                  {e?.minAmount && (
                    <p className="text-xs text-danger">{e.minAmount.message}</p>
                  )}
                </div>
                <div className="space-y-2">
                  <Input
                    placeholder="혜택 이름"
                    aria-label="혜택 이름"
                    aria-invalid={!!e?.name}
                    {...register(`rows.${i}.name`)}
                  />
                  {e?.name && (
                    <p className="text-xs text-danger">{e.name.message}</p>
                  )}
                  <Textarea
                    rows={2}
                    placeholder="혜택 내용"
                    aria-label="혜택 내용"
                    aria-invalid={!!e?.description}
                    {...register(`rows.${i}.description`)}
                  />
                  {e?.description && (
                    <p className="text-xs text-danger">
                      {e.description.message}
                    </p>
                  )}
                </div>
                <div className="space-y-2">
                  <label
                    className="text-xs font-semibold text-muted"
                    htmlFor={`cap-${i}`}
                  >
                    선착순 인원
                  </label>
                  <Input
                    id={`cap-${i}`}
                    type="number"
                    min={1}
                    disabled={unlimited}
                    aria-invalid={!!e?.capacity}
                    {...register(`rows.${i}.capacity`, {
                      setValueAs: (v) =>
                        v === '' || v == null || Number.isNaN(Number(v))
                          ? null
                          : Number(v),
                    })}
                  />
                  <label className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      {...register(`rows.${i}.unlimited`)}
                    />{' '}
                    무제한
                  </label>
                  {e?.capacity && (
                    <p className="text-xs text-danger">{e.capacity.message}</p>
                  )}
                </div>
                <button
                  type="button"
                  aria-label={`${i + 1}번째 혜택 삭제`}
                  onClick={() => remove(i)}
                  className="self-start p-2 text-muted hover:text-danger"
                >
                  <Trash2 size={18} />
                </button>
              </div>
            );
          })}
          <div className="flex justify-between">
            <Button
              variant="secondary"
              disabled={fields.length >= MAX_ROWS}
              onClick={() =>
                append({
                  minAmount: NaN,
                  name: '',
                  description: '',
                  unlimited: true,
                  capacity: null,
                })
              }
              data-testid="benefit-add-row"
            >
              <Plus size={16} /> 혜택 그룹 추가 ({fields.length}/{MAX_ROWS})
            </Button>
            <Button
              type="submit"
              loading={isSubmitting}
              disabled={!isDirty}
              data-testid="benefit-save"
            >
              저장
            </Button>
          </div>
        </form>
      )}
    </Card>
  );
}
