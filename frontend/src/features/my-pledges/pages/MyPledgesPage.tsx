import { useState } from 'react';
import { Link } from 'react-router';
import { EmptyState, ErrorBox, Spinner, Tabs } from '@/shared/ui';
import { useMyPledges, type MyPledge } from '../api';
import { MyPledgeCard } from '../components/MyPledgeCard';

const ACTIVE = ['APPROVED', 'ONGOING'];

function matches(filter: string, p: MyPledge) {
  if (filter === 'ongoing') return ACTIVE.includes(p.projectStatus);
  if (filter === 'ended') return !ACTIVE.includes(p.projectStatus);
  return true;
}

/** B.5.5 내 후원 (UI-06) */
export default function MyPledgesPage() {
  const { data, isPending, error, refetch } = useMyPledges();
  const [filter, setFilter] = useState('all');

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold">내 후원</h1>
      <Tabs
        value={filter}
        onChange={setFilter}
        items={[
          { value: 'all', label: '전체' },
          { value: 'ongoing', label: '진행 중' },
          { value: 'ended', label: '종료' },
        ]}
      />
      {isPending ? (
        <Spinner />
      ) : error ? (
        <ErrorBox error={error} onRetry={() => refetch()} />
      ) : data.filter((p) => matches(filter, p)).length === 0 ? (
        <EmptyState title="후원 내역이 없습니다">
          <Link to="/projects" className="text-brand-700 underline">
            프로젝트 둘러보기
          </Link>
        </EmptyState>
      ) : (
        <div className="space-y-4">
          {data
            .filter((p) => matches(filter, p))
            .map((p) => (
              <MyPledgeCard key={p.pledgeId} pledge={p} />
            ))}
        </div>
      )}
    </div>
  );
}
