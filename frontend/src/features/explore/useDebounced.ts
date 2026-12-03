import { useEffect, useState } from 'react';

/** 입력값을 delay ms 동안 바뀌지 않을 때만 반영 (B.5.2: 미리보기 300ms 디바운스) */
export function useDebounced<T>(value: T, delay = 300) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const id = setTimeout(() => setDebounced(value), delay);
    return () => clearTimeout(id);
  }, [value, delay]);
  return debounced;
}
