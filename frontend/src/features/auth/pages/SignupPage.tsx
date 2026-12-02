import { Link } from 'react-router';
import { Button, Card, Field, Input } from '@/shared/ui';
export default function SignupPage() {
  return (
    <div className="mx-auto max-w-lg">
      <p className="mb-3 text-sm font-semibold text-brand-700">
        START YOUR NEXT CHAPTER
      </p>
      <h1>함께 만드는 새로운 시작</h1>
      <p className="mt-3 mb-8 text-muted">단국 Launch 회원가입</p>
      <Card>
        <div
          role="status"
          className="mb-6 rounded-lg bg-brand-50 p-4 text-sm text-brand-700"
        >
          회원가입 기능을 준비 중입니다. 서비스가 열리면 가입할 수 있어요.
        </div>
        <fieldset disabled className="space-y-5">
          <Field htmlFor="signup-email" label="이메일">
            <Input id="signup-email" type="email" autoComplete="email" />
          </Field>
          <Field htmlFor="signup-name" label="이름">
            <Input id="signup-name" autoComplete="name" />
          </Field>
          <Field htmlFor="department" label="학과 (선택)">
            <Input id="department" />
          </Field>
          <Field
            htmlFor="signup-password"
            label="비밀번호"
            help="8~64자로 입력해 주세요."
          >
            <Input
              id="signup-password"
              type="password"
              autoComplete="new-password"
            />
          </Field>
          <Field htmlFor="password-confirm" label="비밀번호 확인">
            <Input
              id="password-confirm"
              type="password"
              autoComplete="new-password"
            />
          </Field>
          <label className="flex gap-2 text-sm">
            <input type="checkbox" />
            개인정보 수집·이용에 동의합니다.
          </label>
          <label className="flex gap-2 text-sm">
            <input type="checkbox" />
            제3자 정보 제공에 동의합니다.
          </label>
          <Button disabled className="w-full">
            회원가입 준비 중
          </Button>
        </fieldset>
        <p className="mt-6 text-center text-sm">
          <Link to="/login" className="text-brand-700">
            이미 계정이 있나요? 로그인
          </Link>
        </p>
      </Card>
    </div>
  );
}
