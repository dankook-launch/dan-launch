import { useState } from 'react';
import { v4 as uuidv4 } from 'uuid';
export function useIdempotencyKey() {
  const [key, setKey] = useState(() => uuidv4());
  return { key, renew: () => setKey(uuidv4()) };
}
