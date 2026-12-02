export function Spinner() {
  return (
    <span role="status" className="inline-flex items-center gap-2 text-muted">
      <span className="h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent" />
      불러오는 중
    </span>
  );
}
