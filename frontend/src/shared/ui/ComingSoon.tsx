import { Link } from 'react-router';
import { Rocket } from 'lucide-react';
import { Card } from './Card';
export default function ComingSoon() {
  return (
    <Card className="py-20 text-center">
      <Rocket className="mx-auto mb-6 h-12 w-12 text-brand-700" />
      <p className="mb-3 text-sm font-semibold tracking-widest text-brand-700">
        DANKOOK LAUNCH
      </p>
      <h1>새로운 도약을 준비 중입니다</h1>
      <p className="mx-auto mt-4 max-w-lg leading-7 text-muted">
        단국대의 아이디어가 프로젝트가 되는 곳.
        <br />이 화면은 준비 중이며, 곧 만나보실 수 있습니다.
      </p>
      <Link
        to="/projects"
        className="mt-8 inline-block font-semibold text-brand-700"
      >
        프로젝트 탐색으로 →
      </Link>
    </Card>
  );
}
