import { Button } from './Button';
export function Tabs({
  items,
  value,
  onChange,
}: {
  items: { value: string; label: string }[];
  value: string;
  onChange: (value: string) => void;
}) {
  return (
    <div
      aria-label="화면 선택"
      className="flex gap-2 border-b border-line pb-3"
    >
      {items.map((item) => (
        <Button
          key={item.value}
          variant={value === item.value ? 'primary' : 'ghost'}
          aria-pressed={value === item.value}
          onClick={() => onChange(item.value)}
        >
          {item.label}
        </Button>
      ))}
    </div>
  );
}
