import { useEffect, useId, useRef, type ReactNode } from 'react';
import { Button } from './Button';
export function Modal({
  open,
  title,
  onClose,
  children,
}: {
  open: boolean;
  title: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  useEffect(() => {
    const dialog = ref.current;
    if (open && !dialog?.open) dialog?.showModal();
    if (!open && dialog?.open) dialog.close();
  }, [open]);
  return (
    <dialog
      ref={ref}
      aria-labelledby={id}
      onCancel={(e) => {
        e.preventDefault();
        onClose();
      }}
      className="m-auto w-full max-w-lg rounded-2xl p-6 backdrop:bg-black/40"
    >
      <div className="mb-5 flex items-center justify-between">
        <h2 id={id}>{title}</h2>
        <Button variant="ghost" onClick={onClose} aria-label="닫기">
          ×
        </Button>
      </div>
      {children}
    </dialog>
  );
}
