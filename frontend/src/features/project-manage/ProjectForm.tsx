import { formLabels, categories } from './formData';
import { useState } from 'react';
import { LockKeyhole } from 'lucide-react';
import { Button, Card, Field, Input, Textarea } from '@/shared/ui';
import { ApiErrorException } from '@/shared/api/types';
import type { ProjectFormData } from './api';
function localTime(value: string) {
  const d = new Date(value);
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);
}
export function ProjectForm({
  initial,
  editableFields,
  onSubmit,
  pending,
  error,
}: {
  initial: ProjectFormData;
  editableFields: string[];
  onSubmit: (form: ProjectFormData) => void;
  pending: boolean;
  error: unknown;
}) {
  const [form, setForm] = useState(initial);
  const fields = Object.keys(formLabels) as (keyof ProjectFormData)[];
  function set<K extends keyof ProjectFormData>(
    key: K,
    value: ProjectFormData[K],
  ) {
    setForm((f) => ({ ...f, [key]: value }));
  }
  const locked =
    error instanceof ApiErrorException && Array.isArray(error.details.fields)
      ? (error.details.fields as string[])
      : [];
  return (
    <form
      className="space-y-5"
      onSubmit={(e) => {
        e.preventDefault();
        onSubmit(form);
      }}
    >
      <Card className="grid gap-5 md:grid-cols-2">
        {fields.map((key) => {
          const disabled = !editableFields.includes(key);
          const fieldError =
            error instanceof ApiErrorException
              ? error.fieldErrors[key]
              : undefined;
          const full = [
            'problemDescription',
            'category',
            'benefitPolicy',
          ].includes(key);
          return (
            <div key={key} className={full ? 'md:col-span-2' : ''}>
              <Field
                htmlFor={`project-${key}`}
                label={formLabels[key]}
                error={
                  fieldError ??
                  (locked.includes(key)
                    ? '현재 상태에서 수정할 수 없습니다.'
                    : undefined)
                }
              >
                {disabled && (
                  <p className="flex items-center gap-1 text-xs text-muted">
                    <LockKeyhole size={12} />
                    현재 상태에서는 수정할 수 없습니다
                  </p>
                )}
                {key === 'category' || key === 'benefitPolicy' ? (
                  <fieldset
                    disabled={disabled || pending}
                    className="flex flex-wrap gap-3"
                    aria-label={formLabels[key]}
                  >
                    {(key === 'category'
                      ? categories
                      : [
                          ['CUMULATIVE', '누적형'],
                          ['SINGLE', '택1형'],
                        ]
                    ).map(([value, label]) => (
                      <label
                        className="rounded-lg border border-line p-3"
                        key={value}
                      >
                        <input
                          type="radio"
                          name={key}
                          value={value}
                          checked={form[key] === value}
                          onChange={() => set(key, value)}
                        />{' '}
                        {label}
                      </label>
                    ))}
                    {key === 'benefitPolicy' && (
                      <p className="w-full text-sm text-muted">
                        누적형은 금액 이하의 모든 혜택, 택1형은 가장 높은 혜택
                        하나를 지급합니다.
                      </p>
                    )}
                  </fieldset>
                ) : key === 'problemDescription' ? (
                  <Textarea
                    id={`project-${key}`}
                    required
                    disabled={disabled || pending}
                    value={form[key]}
                    onChange={(e) => set(key, e.target.value)}
                    rows={6}
                  />
                ) : key === 'goalAmount' ? (
                  <Input
                    id={`project-${key}`}
                    type="number"
                    min={1}
                    step={1}
                    required
                    disabled={disabled || pending}
                    value={form[key]}
                    onChange={(e) => set(key, Number(e.target.value))}
                  />
                ) : key === 'startAt' || key === 'endAt' ? (
                  <Input
                    id={`project-${key}`}
                    type="datetime-local"
                    required
                    disabled={disabled || pending}
                    value={localTime(form[key])}
                    onChange={(e) => {
                      if (e.target.value)
                        set(key, new Date(e.target.value).toISOString());
                    }}
                  />
                ) : (
                  <Input
                    id={`project-${key}`}
                    type={
                      key === 'releaseDueDate'
                        ? 'date'
                        : key.endsWith('Url')
                          ? 'url'
                          : 'text'
                    }
                    required={key !== 'demoUrl'}
                    disabled={disabled || pending}
                    maxLength={
                      key === 'name'
                        ? 100
                        : key === 'tagline'
                          ? 200
                          : key === 'progressStage'
                            ? 20
                            : key.endsWith('Url')
                              ? 500
                              : undefined
                    }
                    value={form[key] ?? ''}
                    onChange={(e) =>
                      set(
                        key,
                        key === 'demoUrl'
                          ? e.target.value || null
                          : e.target.value,
                      )
                    }
                  />
                )}
              </Field>
              {key === 'imageUrl' && /^https?:\/\//i.test(form.imageUrl) && (
                <img
                  src={form.imageUrl}
                  alt="대표 이미지 미리보기"
                  className="mt-3 max-h-48 rounded-lg object-contain"
                />
              )}
            </div>
          );
        })}
      </Card>
      <Button
        type="submit"
        data-testid="project-save"
        loading={pending}
        disabled={editableFields.length === 0}
      >
        저장
      </Button>
    </form>
  );
}
