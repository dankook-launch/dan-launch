import { useState } from 'react';
import { Button, Field, Input, ConfirmDialog, ErrorBox } from '@/shared/ui';
import { useReleaseMutation } from './api';
export function ReleasePanel({ projectId }: { projectId: number }) {
  const [url, setUrl] = useState(''),
    [open, setOpen] = useState(false);
  const mutation = useReleaseMutation(projectId);
  return (
    <>
      <form
        className="space-y-3"
        onSubmit={(e) => {
          e.preventDefault();
          setOpen(true);
        }}
      >
        <Field htmlFor="release-url" label="출시·공개 URL (선택)">
          <Input
            id="release-url"
            type="url"
            maxLength={500}
            value={url}
            onChange={(e) => setUrl(e.target.value)}
          />
        </Field>
        <Button type="submit" data-testid="release-button">
          출시·공개 등록
        </Button>
      </form>
      <ConfirmDialog
        open={open}
        title="출시·공개 등록"
        loading={mutation.isPending}
        onClose={() => setOpen(false)}
        onConfirm={() =>
          mutation.mutate(url.trim() || null, {
            onSuccess: () => setOpen(false),
          })
        }
      >
        <p>
          출시·공개 완료 상태로 변경합니다. 등록 후에는 프로젝트를 수정할 수
          없습니다.
        </p>
        {mutation.isError && <ErrorBox error={mutation.error} />}
      </ConfirmDialog>
    </>
  );
}
