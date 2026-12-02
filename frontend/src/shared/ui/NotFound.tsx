import { Link } from 'react-router';
export function NotFound() {
  return (
    <div className="py-20 text-center">
      <h1>페이지를 찾을 수 없습니다</h1>
      <Link className="mt-6 inline-block text-brand-700" to="/projects">
        프로젝트 탐색으로 돌아가기
      </Link>
    </div>
  );
}
