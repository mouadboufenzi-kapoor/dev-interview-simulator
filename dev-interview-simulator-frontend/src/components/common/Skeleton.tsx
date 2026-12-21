const LINE_WIDTHS = ['w-full', 'w-5/6', 'w-2/3', 'w-3/4', 'w-1/2'];
const CHIP_WIDTHS = ['w-16', 'w-24', 'w-20', 'w-14', 'w-28', 'w-20', 'w-16', 'w-24'];

export const SkeletonBar = ({ className = '' }: { className?: string }) => (
  <span aria-hidden="true" className={`block animate-pulse rounded bg-text/10 ${className}`} />
);

interface LinesProps {
  label: string;
  rows?: number;
  rowClassName?: string;
  className?: string;
}

export const SkeletonLines = ({ label, rows = 3, rowClassName, className = '' }: LinesProps) => (
  <div role="status" aria-live="polite" className={`space-y-2.5 ${className}`}>
    <span className="sr-only">{label}</span>
    {Array.from({ length: rows }, (_, index) => (
      <SkeletonBar key={index} className={rowClassName ?? `h-3.5 ${LINE_WIDTHS[index % LINE_WIDTHS.length]}`} />
    ))}
  </div>
);

export const SkeletonChips = ({ label, count = 8, className = '' }: { label: string; count?: number; className?: string }) => (
  <div role="status" aria-live="polite" className={`flex flex-wrap gap-2 ${className}`}>
    <span className="sr-only">{label}</span>
    {CHIP_WIDTHS.slice(0, count).map((width, index) => (
      <SkeletonBar key={index} className={`h-8 ${width} rounded-full`} />
    ))}
  </div>
);

export const SkeletonTableRows = ({ columns, rows = 5 }: { columns: number; rows?: number }) => (
  <>
    {Array.from({ length: rows }, (_, row) => (
      <tr key={row} aria-hidden="true">
        {Array.from({ length: columns }, (_, column) => (
          <td key={column} className="px-6 py-4">
            <SkeletonBar className={`h-3.5 ${column === 0 ? 'w-3/4' : 'w-1/2'}`} />
          </td>
        ))}
      </tr>
    ))}
  </>
);
