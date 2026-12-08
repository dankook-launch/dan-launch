import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { useForm, useWatch } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { api } from '@/shared/api/client';
import { ApiErrorException } from '@/shared/api/types';
import { Button, Card, Field, Input, ErrorBox } from '@/shared/ui';
const schema = z
  .object({
    email: z
      .string()
      .trim()
      .toLowerCase()
      .pipe(z.email('이메일을 확인해 주세요.').max(100)),
    password: z.string().min(8, '8자 이상 입력해 주세요.').max(64),
    passwordConfirm: z.string(),
    name: z.string().trim().min(1, '이름을 입력해 주세요.').max(30),
    department: z.string().max(50),
    agreePrivacy: z.boolean(),
    agreeThirdParty: z.boolean(),
  })
  .refine((v) => v.password === v.passwordConfirm, {
    path: ['passwordConfirm'],
    message: '비밀번호가 일치하지 않습니다.',
  });
type Form = z.infer<typeof schema>;
export default function SignupPage() {
  const navigate = useNavigate();
  const [error, setError] = useState<unknown>();
  const {
    register,
    handleSubmit,
    setError: fieldError,
    control,
    formState: { errors, isSubmitting },
  } = useForm<Form>({
    resolver: zodResolver(schema),
    defaultValues: {
      department: '',
      agreePrivacy: false,
      agreeThirdParty: false,
    },
  });
  const [privacy, thirdParty] = useWatch({
    control,
    name: ['agreePrivacy', 'agreeThirdParty'],
  });
  async function submit(values: Form) {
    setError(undefined);
    try {
      await api.post('/auth/signup', values);
      navigate('/login?signup=1', { replace: true });
    } catch (e) {
      setError(e);
      if (e instanceof ApiErrorException)
        for (const [key, message] of Object.entries(e.fieldErrors))
          if (key in schema.shape) fieldError(key as keyof Form, { message });
    }
  }
  return (
    <div className="mx-auto max-w-[440px]">
      <h1>함께 만드는 새로운 시작</h1>
      <p className="mt-3 mb-8 text-muted">단국 Launch 회원가입</p>
      <Card>
        <form onSubmit={handleSubmit(submit)} className="space-y-5">
          {error !== undefined && <ErrorBox error={error} />}
          <Field
            htmlFor="signup-email"
            label="이메일"
            error={errors.email?.message}
          >
            <Input
              id="signup-email"
              data-testid="signup-email"
              type="email"
              autoComplete="email"
              {...register('email')}
            />
          </Field>
          <Field
            htmlFor="signup-password"
            label="비밀번호"
            help="8~64자 (UTF-8 72바이트 이내)"
            error={errors.password?.message}
          >
            <Input
              id="signup-password"
              type="password"
              autoComplete="new-password"
              {...register('password')}
            />
          </Field>
          <Field
            htmlFor="password-confirm"
            label="비밀번호 확인"
            error={errors.passwordConfirm?.message}
          >
            <Input
              id="password-confirm"
              type="password"
              autoComplete="new-password"
              {...register('passwordConfirm')}
            />
          </Field>
          <Field
            htmlFor="signup-name"
            label="이름"
            error={errors.name?.message}
          >
            <Input id="signup-name" autoComplete="name" {...register('name')} />
          </Field>
          <Field
            htmlFor="department"
            label="학과 (선택)"
            error={errors.department?.message}
          >
            <Input id="department" {...register('department')} />
          </Field>
          <label className="flex gap-2 text-sm">
            <input type="checkbox" {...register('agreePrivacy')} />
            개인정보 수집·이용에 동의합니다. (필수)
          </label>
          <details className="text-sm text-muted">
            <summary>수집·이용 내용 보기</summary>
            <p>
              이메일, 이름, 학과(선택)를 회원 식별과 프로젝트 서비스 제공에
              이용하며 가입 동의 일시를 기록합니다. 서비스 이용 기간 동안
              보관하며, 거래 기록은 관련 보존 의무에 따라 관리합니다.
            </p>
          </details>
          <label className="flex gap-2 text-sm">
            <input type="checkbox" {...register('agreeThirdParty')} />
            제3자 정보 제공에 동의합니다. (필수)
          </label>
          <details className="text-sm text-muted">
            <summary>제3자 제공 내용 보기</summary>
            <p>
              후원한 프로젝트의 개발팀에 이름, 이메일, 후원 금액, 받을 혜택을
              제공하여 혜택 전달과 후원 내역 확인에 이용합니다.
            </p>
          </details>
          <Button
            data-testid="signup-submit"
            type="submit"
            className="w-full"
            loading={isSubmitting}
            disabled={!privacy || !thirdParty}
          >
            회원가입
          </Button>
        </form>
        <p className="mt-6 text-center text-sm">
          <Link to="/login" className="text-brand-700">
            이미 계정이 있나요? 로그인
          </Link>
        </p>
      </Card>
    </div>
  );
}
