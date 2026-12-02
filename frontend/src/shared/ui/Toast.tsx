import { useState, useCallback, type ReactNode } from 'react';
import { ToastContext } from './toastContext';
export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<{ id: string; message: string }[]>([]);
  const notify = useCallback((message: string) => {
    const id = crypto.randomUUID();
    setItems((items) => [...items, { id, message }]);
  }, []);
  return (
    <ToastContext value={notify}>
      {children}
      <div aria-live="polite" className="fixed right-6 bottom-6 z-50 space-y-2">
        {items.map((item) => (
          <div
            key={item.id}
            className="flex max-w-md gap-6 rounded-xl bg-ink p-4 text-white shadow-xl"
          >
            {item.message}
            <button
              aria-label="알림 닫기"
              onClick={() =>
                setItems((items) => items.filter((x) => x.id !== item.id))
              }
            >
              ×
            </button>
          </div>
        ))}
      </div>
    </ToastContext>
  );
}
