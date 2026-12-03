import { useSearchParams } from 'react-router';
import { cn } from '@/shared/lib/cn';
import { label } from '@/shared/lib/format';
import { EmptyState, ErrorBox, Pagination, Spinner } from '@/shared/ui';
import { useProjects, type Category } from '../api';
import { ProjectCardView } from '../components/ProjectCardView';

const CATEGORIES: (Category | null)[] = [
  null,
  'DIGITAL',
  'PERFORMANCE',
  'PUBLICATION',
  'EVENT',
];

/** B.5.1 프로젝트 탐색 (사이트 첫 화면) */
export default function ExplorePage() {
  const [params, setParams] = useSearchParams();
  const raw = params.get('category');
  const category = CATEGORIES.includes(raw as Category)
    ? (raw as Category)
    : null;
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0);
  const { data, isPending, error, refetch } = useProjects(category, page);

  function select(next: Category | null) {
    const p = new URLSearchParams();
    if (next) p.set('category', next);
    setParams(p);
  }

  return (
    <div className="space-y-6">
      <section className="rounded-2xl bg-gradient-to-r from-brand-600 to-brand-500 px-8 py-6 text-white">
        <h1 className="text-2xl font-bold">
          단국대 학생 팀의 첫 출시를 함께 만드세요
        </h1>
        <p className="mt-1 text-brand-50">
          지금 진행 중인 프로젝트 {data ? data.totalElements : '–'}개
        </p>
      </section>

      <nav className="sticky top-16 z-10 -mx-2 flex flex-wrap items-center gap-2 rounded-xl bg-white/70 px-2 py-2 backdrop-blur">
        {CATEGORIES.map((c) => (
          <button
            key={c ?? 'ALL'}
            type="button"
            aria-pressed={category === c}
            onClick={() => select(c)}
            className={cn(
              'rounded-full px-4 py-1.5 text-sm font-semibold',
              category === c
                ? 'bg-brand-700 text-white'
                : 'bg-white text-muted hover:bg-brand-50',
            )}
          >
            {c ? label('category', c) : '전체'}
          </button>
        ))}
        <span className="ml-auto text-sm text-muted">마감이 가까운 순</span>
      </nav>

      {isPending ? (
        <Spinner />
      ) : error ? (
        <ErrorBox error={error} onRetry={() => refetch()} />
      ) : data.content.length === 0 ? (
        <EmptyState title="진행 중인 프로젝트가 없습니다" />
      ) : (
        <>
          <div className="grid grid-cols-3 gap-5 xl:grid-cols-4">
            {data.content.map((p) => (
              <ProjectCardView key={p.projectId} project={p} />
            ))}
          </div>
          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            onChange={(next) => {
              const p = new URLSearchParams(params);
              p.set('page', String(next));
              setParams(p);
            }}
          />
        </>
      )}
    </div>
  );
}
