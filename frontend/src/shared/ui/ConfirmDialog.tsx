import type { ReactNode } from 'react';
import { Modal } from './Modal';
import { Button } from './Button';
export function ConfirmDialog({
  open,
  title,
  children,
  onConfirm,
  onClose,
  loading = false,
}: {
  open: boolean;
  title: string;
  children: ReactNode;
  onConfirm: () => void;
  onClose: () => void;
  loading?: boolean;
}) {
  return (
    <Modal
      open={open}
      title={title}
      onClose={() => {
        if (!loading) onClose();
      }}
    >
      {children}
      <div className="mt-6 flex justify-end gap-2">
        <Button variant="secondary" disabled={loading} onClick={onClose}>
          취소
        </Button>
        <Button loading={loading} onClick={onConfirm}>
          확인
        </Button>
      </div>
    </Modal>
  );
}
