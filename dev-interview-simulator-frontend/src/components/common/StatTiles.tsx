import { useEffect, useRef, useState } from 'react';

export interface StatItem {
  value: number;
  label: string;
  suffix?: string;
}

const nf = new Intl.NumberFormat('fr-FR');

const prefersReducedMotion = () =>
  typeof window !== 'undefined' &&
  window.matchMedia('(prefers-reduced-motion: reduce)').matches;

function useInView<T extends Element>(threshold = 0.35) {
  const ref = useRef<T>(null);
  const [seen, setSeen] = useState(false);
  useEffect(() => {
    const el = ref.current;
    if (!el || seen) return;
    if (typeof IntersectionObserver === 'undefined') {
      setSeen(true);
      return;
    }
    const io = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting) {
          setSeen(true);
          io.disconnect();
        }
      },
      { threshold }
    );
    io.observe(el);
    return () => io.disconnect();
  }, [seen, threshold]);
  return { ref, seen };
}

function useCountUp(target: number, start: boolean, reduce: boolean, duration = 900) {
  const [value, setValue] = useState(reduce ? target : 0);
  useEffect(() => {
    if (reduce) {
      setValue(target);
      return;
    }
    if (!start) return;
    let raf = 0;
    let t0: number | null = null;
    const tick = (ts: number) => {
      if (t0 === null) t0 = ts;
      const p = Math.min((ts - t0) / duration, 1);
      setValue(Math.round(target * (1 - Math.pow(1 - p, 3))));
      if (p < 1) raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [target, start, reduce, duration]);
  return value;
}

const StatTile = ({
  item,
  start,
  reduce,
}: {
  item: StatItem;
  start: boolean;
  reduce: boolean;
}) => {
  const current = useCountUp(item.value, start, reduce);
  const suffix = item.suffix ?? '';
  return (
    <li className="flex min-w-0 flex-col items-center gap-2 px-2 py-3.5 md:py-[18px]">
      <span className="sr-only">{`${nf.format(item.value)}${suffix} ${item.label}`}</span>
      <span
        aria-hidden="true"
        className="whitespace-nowrap font-reading text-[18px] font-bold leading-none tracking-[-0.03em] tabular-nums text-white min-[340px]:text-[20px] md:text-[30px]"
      >
        {nf.format(current)}
        {suffix && <span className="text-accent">{current >= item.value ? suffix : ''}</span>}
      </span>
      <span
        aria-hidden="true"
        className="max-w-full truncate font-mono text-[10px] font-bold uppercase tracking-[0.08em] text-white/85"
      >
        {item.label}
      </span>
    </li>
  );
};

export const StatTiles = ({ items, className = '' }: { items: StatItem[]; className?: string }) => {
  const reduce = prefersReducedMotion();
  const { ref, seen } = useInView<HTMLUListElement>();
  return (
    <ul
      ref={ref}
      className={`grid w-full min-w-0 grid-cols-3 divide-x divide-white/25 rounded-[6px] border-2 border-[#0a2342] bg-[#123a64] text-center shadow-[4px_4px_0_var(--color-accent)] ${className}`}
    >
      {items.slice(0, 3).map((item) => (
        <StatTile key={item.label} item={item} start={seen} reduce={reduce} />
      ))}
    </ul>
  );
};
