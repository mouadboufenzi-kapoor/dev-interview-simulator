import type { DifficultyLevel } from '../types';
import { DIFFICULTY_LABELS } from '../utils/resultAnalysis';

interface Props {
  level: DifficultyLevel;
}

const LEVEL_STYLES: Record<DifficultyLevel, string> = {
  JUNIOR: 'bg-canvas-subtle text-ink-secondary',
  INTERMEDIATE: 'bg-navy-100 text-navy-900',
  ADVANCED: 'bg-navy-900 text-white',
};

export const LevelRankTag = ({ level }: Props) => {
  const label = DIFFICULTY_LABELS[level];

  return (
    <span
      aria-label={`Niveau : ${label}`}
      className={`inline-flex flex-shrink-0 items-center gap-1.5 whitespace-nowrap rounded-full px-2.5 py-1 text-[11px] font-semibold ${LEVEL_STYLES[level]}`}
    >
      <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-current opacity-70" />
      {label}
    </span>
  );
};
