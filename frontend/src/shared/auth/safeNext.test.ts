import { describe, expect, it } from 'vitest';
import { safeNext } from './safeNext';
describe('login return path', () => {
  it('preserves internal paths and query strings', () =>
    expect(safeNext('/me/pledges?page=1')).toBe('/me/pledges?page=1'));
  it.each([
    null,
    '/login?next=/teams',
    '/signup',
    'https://evil.test',
    '//evil.test',
    '/\\evil.test',
    '/\r\nevil.test',
  ])('rejects external or malformed destination %s', (next) =>
    expect(safeNext(next)).toBe('/projects'),
  );
});
