import type { TableHTMLAttributes } from 'react';
export function Table(props: TableHTMLAttributes<HTMLTableElement>) {
  return (
    <div className="overflow-x-auto rounded-xl border border-line bg-white">
      <table
        {...props}
        className="w-full text-left text-sm [&_th]:bg-gray-50 [&_th]:p-3 [&_td]:border-t [&_td]:border-line [&_td]:p-3"
      />
    </div>
  );
}
