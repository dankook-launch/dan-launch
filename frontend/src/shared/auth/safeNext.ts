export function safeNext(next: string | null) {
  return next?.startsWith('/') &&
    !next.startsWith('//') &&
    !/^\/(login|signup)([/?#]|$)/.test(next) &&
    !next.includes('\\') &&
    !/[\r\n]/.test(next)
    ? next
    : '/projects';
}
