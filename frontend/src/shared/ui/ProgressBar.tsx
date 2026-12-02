export function ProgressBar({ percent }: { percent: number }) {
  const value = Number.isFinite(percent) ? Math.max(0, percent) : 0;
  return (
    <div>
      <div
        role="progressbar"
        aria-label="목표 달성률"
        aria-valuenow={Math.min(100, value)}
        aria-valuemin={0}
        aria-valuemax={100}
        className="h-2 overflow-hidden rounded-full bg-gray-100"
      >
        <div
          className="h-full bg-brand-600"
          style={{ width: `${Math.min(100, value)}%` }}
        />
      </div>
      <p className="mt-2 text-sm text-brand-700">{value}% 달성</p>
    </div>
  );
}
