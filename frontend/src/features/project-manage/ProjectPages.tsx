import { useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Button,
  Card,
  Field,
  Input,
  Textarea,
  ErrorBox,
  Spinner,
  Table,
  Money,
  DateTime,
  StatusBadge,
  Tabs,
  ConfirmDialog,
  useToast,
  NotFound,
} from '@/shared/ui';
import { ApiErrorException } from '@/shared/api/types';
import { BenefitEditor } from '@/features/benefit';
import { useWallet, walletKeys } from '@/features/wallet';
import { ProjectForm } from './ProjectForm';
import { initialProject, formLabels } from './formData';
import { ProjectManageHeader } from './ProjectManageHeader';
import { ReviewHistory } from './ReviewHistory';
import {
  useTeamProjects,
  createProject,
  updateProject,
  useProjectManage,
  projectKey,
  useReviews,
  requestReview,
  useNotices,
  createNotice,
  type ProjectManage,
} from './api';
export function TeamProjectsPage() {
  const id = Number(useParams().teamId),
    q = useTeamProjects(id);
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap justify-between gap-3">
        <h1>팀 프로젝트</h1>
        <Link
          className="font-semibold text-brand-700"
          to={`/teams/${id}/projects/new`}
        >
          새 프로젝트 만들기
        </Link>
      </div>
      {q.isPending ? (
        <Spinner />
      ) : q.isError ? (
        <ErrorBox error={q.error} />
      ) : q.data.length === 0 ? (
        <Card>아직 프로젝트가 없습니다.</Card>
      ) : (
        <Table>
          <thead>
            <tr>
              <th>프로젝트명</th>
              <th>분류</th>
              <th>상태</th>
              <th>목표</th>
              <th>모집 기간</th>
              <th>관리</th>
            </tr>
          </thead>
          <tbody>
            {q.data.map((p) => (
              <tr key={p.projectId}>
                <td>{p.name}</td>
                <td>{p.category}</td>
                <td>
                  <StatusBadge group="projectStatus" code={p.status} />
                </td>
                <td>
                  <Money value={p.goalAmount} />
                </td>
                <td>
                  <DateTime value={p.startAt} />
                  <br />
                  <DateTime value={p.endAt} />
                </td>
                <td>
                  <Link to={`/manage/projects/${p.projectId}`}>편집</Link>
                  {['SUCCEEDED', 'RELEASED', 'FAILED'].includes(p.status) && (
                    <div className="mt-2 flex gap-3">
                      <Link to={`/manage/projects/${p.projectId}/rewards`}>
                        리워드
                      </Link>
                      <Link to={`/manage/projects/${p.projectId}/settlement`}>
                        정산·출시
                      </Link>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </div>
  );
}
export function NewProjectPage() {
  const team = Number(useParams().teamId),
    navigate = useNavigate(),
    client = useQueryClient();
  const [initial] = useState(initialProject);
  const create = useMutation({
    mutationFn: (form: typeof initial) => createProject(team, form),
    onSuccess: async ({ projectId }) => {
      await client.invalidateQueries({ queryKey: ['teamProjects', team] });
      navigate(`/manage/projects/${projectId}?tab=benefits`);
    },
  });
  return (
    <div className="space-y-6">
      <h1>새 프로젝트</h1>
      {create.isError && <ErrorBox error={create.error} />}
      <ProjectForm
        initial={initial}
        editableFields={Object.keys(formLabels)}
        onSubmit={(v) => create.mutate(v)}
        pending={create.isPending}
        error={create.error}
      />
    </div>
  );
}
export function ProjectPage() {
  const id = Number(useParams().projectId),
    q = useProjectManage(id),
    client = useQueryClient(),
    toast = useToast();
  const [params, setParams] = useSearchParams();
  const tab = params.get('tab') ?? 'info';
  const save = useMutation({
    mutationFn: (form: ProjectManage['form']) => updateProject(id, form),
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: projectKey(id) });
      await client.invalidateQueries({ queryKey: ['teamProjects'] });
      toast('저장했습니다.');
    },
  });
  if (!Number.isSafeInteger(id) || id <= 0) return <NotFound />;
  if (q.isPending) return <Spinner />;
  if (q.isError) return <ErrorBox error={q.error} />;
  const p = q.data;
  return (
    <div className="space-y-6">
      <ProjectManageHeader project={p} />
      <Tabs
        items={[
          { value: 'info', label: '기본 정보' },
          { value: 'benefits', label: '혜택 그룹' },
          { value: 'reviews', label: '심사' },
          { value: 'notices', label: '소식' },
        ]}
        value={tab}
        onChange={(value) => setParams({ tab: value })}
      />
      {tab === 'benefits' ? (
        <BenefitEditor projectId={id} />
      ) : tab === 'reviews' ? (
        <ReviewTab project={p} />
      ) : tab === 'notices' ? (
        <NoticesTab id={id} />
      ) : (
        <>
          {save.isError && <ErrorBox error={save.error} />}
          <ProjectForm
            key={JSON.stringify(p.form) + p.status}
            initial={p.form}
            editableFields={p.editableFields}
            onSubmit={(v) => save.mutate(v)}
            pending={save.isPending}
            error={save.error}
          />
        </>
      )}
    </div>
  );
}
function ReviewTab({ project: p }: { project: ProjectManage }) {
  const q = useReviews(p.projectId),
    wallet = useWallet(),
    client = useQueryClient();
  const [open, setOpen] = useState(false);
  const send = useMutation({
    mutationFn: () => requestReview(p.projectId),
    onSuccess: async () => {
      setOpen(false);
      await Promise.all([
        client.invalidateQueries({ queryKey: projectKey(p.projectId) }),
        client.invalidateQueries({ queryKey: ['projectReviews', p.projectId] }),
        client.invalidateQueries({ queryKey: walletKeys.all }),
        client.invalidateQueries({ queryKey: ['teamProjects'] }),
      ]);
    },
  });
  const missing =
    send.error instanceof ApiErrorException &&
    Array.isArray(send.error.details.missing)
      ? (send.error.details.missing as string[])
      : [];
  return (
    <div className="space-y-5">
      {q.isPending ? (
        <Spinner />
      ) : q.isError ? (
        <ErrorBox error={q.error} />
      ) : (
        <ReviewHistory reviews={q.data} />
      )}
      <p>
        등록비 납부:{' '}
        {p.regFeePaid
          ? '완료 (재요청 시 추가 차감 없음)'
          : '첫 요청 시 10,000원'}
      </p>
      {p.canRequestReview && (
        <Button
          data-testid="review-request-button"
          onClick={() => {
            send.reset();
            setOpen(true);
          }}
        >
          심사 요청
        </Button>
      )}
      <ConfirmDialog
        open={open}
        title="심사 요청"
        loading={send.isPending}
        onClose={() => setOpen(false)}
        onConfirm={() => send.mutate()}
      >
        {p.regFeePaid ? (
          <p>보완 후 재요청은 추가 차감이 없습니다.</p>
        ) : (
          <>
            <p>등록비 10,000원이 차감됩니다.</p>
            {wallet.data && (
              <p>
                현재 잔액 <Money value={wallet.data.balance} /> → 예상 잔액{' '}
                <Money value={wallet.data.balance - p.regFeeAmount} />
              </p>
            )}
            <Link className="text-brand-700 underline" to="/me/wallet">
              지갑 충전하기
            </Link>
          </>
        )}
        {send.isError && <ErrorBox error={send.error} />}
        {missing.length > 0 && (
          <ul className="mt-3 list-disc pl-5 text-danger">
            {missing.map((m) => (
              <li key={m}>{m}</li>
            ))}
          </ul>
        )}
      </ConfirmDialog>
    </div>
  );
}
function NoticesTab({ id }: { id: number }) {
  const q = useNotices(id),
    client = useQueryClient();
  const [title, setTitle] = useState(''),
    [body, setBody] = useState('');
  const post = useMutation({
    mutationFn: () => createNotice(id, { title, body }),
    onSuccess: async () => {
      setTitle('');
      setBody('');
      await client.invalidateQueries({ queryKey: ['projectNotices', id] });
    },
  });
  return (
    <div className="space-y-5">
      <Card>
        <form
          className="space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            post.mutate();
          }}
        >
          <Field htmlFor="notice-title" label="소식 제목">
            <Input
              id="notice-title"
              required
              maxLength={100}
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>
          <Field htmlFor="notice-body" label="소식 본문">
            <Textarea
              id="notice-body"
              required
              rows={5}
              value={body}
              onChange={(e) => setBody(e.target.value)}
            />
          </Field>
          {post.isError && <ErrorBox error={post.error} />}
          <Button type="submit" loading={post.isPending}>
            소식 등록
          </Button>
        </form>
      </Card>
      {q.isPending ? (
        <Spinner />
      ) : q.isError ? (
        <ErrorBox error={q.error} />
      ) : q.data.length === 0 ? (
        <p>등록된 소식이 없습니다.</p>
      ) : (
        q.data.map((n) => (
          <Card key={n.noticeId}>
            <h2>{n.title}</h2>
            <p className="my-2 text-sm text-muted">
              {n.authorName} · <DateTime value={n.createdAt} />
            </p>
            <p className="whitespace-pre-wrap">{n.body}</p>
          </Card>
        ))
      )}
    </div>
  );
}
