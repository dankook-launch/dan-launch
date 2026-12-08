import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { api } from '@/shared/api/client';
import { fetchMe } from '@/shared/auth/useMe';
import { resetSession } from '@/shared/auth/resetSession';
import { safeNext } from '@/shared/auth/safeNext';
import { Button, Card, Field, Input, ErrorBox } from '@/shared/ui';
const schema = z.object({
  email: z.email('이메일을 확인해 주세요.').max(100),
  password: z.string().min(1, '비밀번호를 입력해 주세요.'),
});
type Form = z.infer<typeof schema>;
export default function LoginPage() {
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<Form>({ resolver: zodResolver(schema) });
  const [error, setError] = useState<unknown>();
  const client = useQueryClient();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  async function submit(values: Form) {
    setError(undefined);
    try {
      await api.post('/auth/login', values);
      const me = await fetchMe();
      await resetSession(client, me);
      navigate(safeNext(params.get('next')), { replace: true });
    } catch (error) {
      setError(error);
    }
  }
  return (
    <div className="mx-auto max-w-md py-6">
      <p className="mb-3 text-sm font-semibold text-brand-700">WELCOME BACK</p>
      <h1>반가워요, 다시 만나요.</h1>
      <p className="mt-3 mb-8 text-muted">
        로그인하고 단국대의 새로운 도약에 함께해요.
      </p>
      <Card>
        {params.get('signup') === '1' && (
          <p role="status" className="mb-5 text-brand-700">
            가입이 완료되었습니다. 로그인해 주세요.
          </p>
        )}
        <form onSubmit={handleSubmit(submit)} className="space-y-5">
          {error !== undefined && <ErrorBox error={error} />}
          <Field htmlFor="email" label="이메일" error={errors.email?.message}>
            <Input
              id="email"
              data-testid="login-email"
              type="email"
              autoComplete="username"
              {...register('email')}
            />
          </Field>
          <Field
            htmlFor="password"
            label="비밀번호"
            error={errors.password?.message}
          >
            <Input
              id="password"
              data-testid="login-password"
              type="password"
              autoComplete="current-password"
              {...register('password')}
            />
          </Field>
          <Button
            data-testid="login-submit"
            type="submit"
            loading={isSubmitting}
            className="w-full"
          >
            로그인
          </Button>
        </form>
        <p className="mt-6 text-center text-sm text-muted">
          처음 오셨나요?{' '}
          <Link className="font-semibold text-brand-700" to="/signup">
            회원가입
          </Link>
        </p>
      </Card>
    </div>
  );
}
