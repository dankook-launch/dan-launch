import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Button,
  Card,
  Field,
  Input,
  Textarea,
  Modal,
  ConfirmDialog,
  ErrorBox,
  Spinner,
  DateTime,
} from '@/shared/ui';
import {
  teamKeys,
  useTeams,
  useTeam,
  createTeam,
  addMember,
  removeMember,
  delegateLeader,
  leaveTeam,
} from './api';
export function TeamsPage() {
  const teams = useTeams(),
    client = useQueryClient(),
    navigate = useNavigate();
  const [open, setOpen] = useState(false),
    [name, setName] = useState(''),
    [description, setDescription] = useState('');
  const create = useMutation({
    mutationFn: () => createTeam({ name: name.trim(), description }),
    onSuccess: async ({ teamId }) => {
      await client.invalidateQueries({ queryKey: teamKeys.all });
      navigate(`/teams/${teamId}`);
    },
  });
  return (
    <div className="space-y-6">
      <div className="flex justify-between">
        <h1>내 개발팀</h1>
        <Button
          data-testid="team-create"
          onClick={() => {
            create.reset();
            setOpen(true);
          }}
        >
          팀 만들기
        </Button>
      </div>
      {teams.isPending ? (
        <Spinner />
      ) : teams.isError ? (
        <ErrorBox error={teams.error} />
      ) : teams.data.length === 0 ? (
        <Card>아직 가입한 팀이 없습니다. 새 팀을 만들어 보세요.</Card>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {teams.data.map((t) => (
            <Card key={t.teamId}>
              <Link
                className="text-xl font-bold text-brand-700"
                to={`/teams/${t.teamId}`}
              >
                {t.name}
              </Link>
              <p className="mt-3">
                {t.myRole === 'LEADER' ? '대표' : '팀원'} · 팀원{' '}
                {t.activeMemberCount}명 · 프로젝트 {t.projectCount}개
              </p>
            </Card>
          ))}
        </div>
      )}
      <Modal
        open={open}
        title="개발팀 만들기"
        onClose={() => {
          if (!create.isPending) setOpen(false);
        }}
      >
        <form
          className="space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            create.mutate();
          }}
        >
          {create.isError && <ErrorBox error={create.error} />}
          <Field htmlFor="team-name" label="팀 이름">
            <Input
              id="team-name"
              required
              maxLength={50}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>
          <Field htmlFor="team-description" label="팀 소개 (선택)">
            <Textarea
              id="team-description"
              maxLength={500}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </Field>
          <Button
            type="submit"
            loading={create.isPending}
            disabled={!name.trim()}
          >
            만들기
          </Button>
        </form>
      </Modal>
    </div>
  );
}
type Action =
  | { type: 'remove' | 'delegate'; memberId: number; name: string }
  | { type: 'leave' };
export function TeamPage() {
  const id = Number(useParams().teamId),
    team = useTeam(id),
    client = useQueryClient(),
    navigate = useNavigate();
  const [email, setEmail] = useState(''),
    [action, setAction] = useState<Action | null>(null);
  const refresh = () => client.invalidateQueries({ queryKey: teamKeys.all });
  const add = useMutation({
    mutationFn: () => addMember(id, email.trim().toLowerCase()),
    onSuccess: async () => {
      setEmail('');
      await refresh();
    },
  });
  const change = useMutation({
    mutationFn: (a: Action) =>
      a.type === 'leave'
        ? leaveTeam(id)
        : a.type === 'remove'
          ? removeMember(id, a.memberId)
          : delegateLeader(id, a.memberId),
    onSuccess: async (_, a) => {
      setAction(null);
      if (a.type === 'leave') {
        client.removeQueries({ queryKey: teamKeys.detail(id) });
        navigate('/teams');
      }
      await refresh();
    },
  });
  if (team.isPending) return <Spinner />;
  if (team.isError) return <ErrorBox error={team.error} />;
  const t = team.data,
    leader = t.myRole === 'LEADER';
  return (
    <div className="space-y-6">
      <Link to="/teams">← 내 팀</Link>
      <h1>{t.name}</h1>
      <p>{t.description}</p>
      <p className="text-sm text-muted">생성일 {t.createdOn}</p>
      <Link
        className="text-brand-700 font-semibold"
        to={`/teams/${id}/projects`}
      >
        팀 프로젝트 관리 →
      </Link>
      {leader && (
        <Card>
          <form
            className="flex flex-wrap items-end gap-3"
            onSubmit={(e) => {
              e.preventDefault();
              add.mutate();
            }}
          >
            <Field htmlFor="member-email" label="가입된 회원의 이메일">
              <Input
                id="member-email"
                data-testid="team-add-member-email"
                type="email"
                required
                maxLength={100}
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </Field>
            <Button data-testid="team-add-member-submit" type="submit" loading={add.isPending}>
              팀원 추가
            </Button>
          </form>
          {add.isError && <ErrorBox error={add.error} />}
        </Card>
      )}
      <Card>
        <h2>활동 중인 팀원</h2>
        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead>
              <tr>
                <th>이름 / 이메일</th>
                <th>역할</th>
                <th>가입일</th>
                <th>관리</th>
              </tr>
            </thead>
            <tbody>
              {t.members
                .filter((m) => m.status === 'ACTIVE')
                .map((m) => (
                  <tr
                    key={`${m.memberId}-${m.joinedAt}`}
                    className="border-t border-line"
                  >
                    <td className="py-4">
                      {m.name}
                      <p className="text-sm text-muted">{m.email}</p>
                    </td>
                    <td>{m.role === 'LEADER' ? '대표' : '팀원'}</td>
                    <td>
                      <DateTime value={m.joinedAt} />
                    </td>
                    <td>
                      {leader && m.role !== 'LEADER' && (
                        <div className="flex gap-2">
                          <Button
                            data-testid={`team-delegate-${m.memberId}`}
                            variant="secondary"
                            onClick={() => {
                              change.reset();
                              setAction({
                                type: 'delegate',
                                memberId: m.memberId,
                                name: m.name,
                              });
                            }}
                          >
                            대표 위임
                          </Button>
                          <Button
                            variant="ghost"
                            onClick={() => {
                              change.reset();
                              setAction({
                                type: 'remove',
                                memberId: m.memberId,
                                name: m.name,
                              });
                            }}
                          >
                            내보내기
                          </Button>
                        </div>
                      )}
                    </td>
                  </tr>
                ))}
            </tbody>
          </table>
        </div>
      </Card>
      <details>
        <summary>
          탈퇴·내보내기 이력 (
          {t.members.filter((m) => m.status === 'LEFT').length})
        </summary>
        {t.members
          .filter((m) => m.status === 'LEFT')
          .map((m) => (
            <p key={`${m.memberId}-${m.joinedAt}`} className="my-3">
              {m.name} · {m.email} · 가입 <DateTime value={m.joinedAt} /> · 탈퇴{' '}
              {m.leftAt && <DateTime value={m.leftAt} />}
            </p>
          ))}
      </details>
      <div>
        <Button
          variant="secondary"
          disabled={leader}
          onClick={() => {
            change.reset();
            setAction({ type: 'leave' });
          }}
        >
          팀 탈퇴
        </Button>
        {leader && (
          <p className="mt-2 text-sm text-muted">
            대표는 다른 팀원에게 대표를 위임한 뒤 탈퇴할 수 있습니다.
          </p>
        )}
      </div>
      <ConfirmDialog
        open={action !== null}
        title={
          action?.type === 'delegate'
            ? '대표 위임'
            : action?.type === 'remove'
              ? '팀원 내보내기'
              : '팀 탈퇴'
        }
        loading={change.isPending}
        onClose={() => setAction(null)}
        onConfirm={() => {
          if (action) change.mutate(action);
        }}
      >
        <p>
          {action?.type === 'leave'
            ? '탈퇴하면 팀과 프로젝트 관리 권한이 사라집니다.'
            : action?.type === 'delegate'
              ? `${action.name}님에게 대표를 위임하면 본인은 일반 팀원이 됩니다.`
              : `${action?.name}님을 내보내면 팀 관리 권한이 사라집니다.`}
        </p>
        {change.isError && <ErrorBox error={change.error} />}
      </ConfirmDialog>
    </div>
  );
}
