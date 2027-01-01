import type { ReactNode } from 'react';
import { ArrowRight, Check, Circle } from 'lucide-react';
import { panelCard } from '../styles/ui';
import type { DifficultyLevel, UserLevelProgress } from '../types';
import type { UserStats } from '../api/userStatsApi';
import { DIFFICULTY_LABELS } from '../utils/resultAnalysis';
import { Badge } from './common/Badge';
import { Button } from './common/Button';
import { LevelRankTag } from './LevelRankTag';
import { SkeletonLines } from './common/Skeleton';

interface Props {
  level: UserLevelProgress | null;
  loading: boolean;
  error: boolean;
  stats: UserStats | null;
  statsLoading: boolean;
  statsError: boolean;
  onStartAtLevel: (difficulty: DifficultyLevel) => void;
}

const Kpi = ({ value, label }: { value: string; label: string }) => (
  <div className="min-w-0">
    <p className="font-serif text-2xl font-bold leading-none text-navy-900 sm:text-3xl">{value}</p>
    <p className="mt-1.5 text-[11px] leading-tight text-ink-muted">{label}</p>
  </div>
);

const FULL_PROGRESS = 100;

const clamped = (value: number) => Math.min(FULL_PROGRESS, Math.max(0, value));

const MISSING_THEMES_PROGRESS_CAP = 95;

interface Condition {
  label: string;
  value: string;
  target: string;
  met: boolean;
}

const estimatedSimulationsNeeded = (level: UserLevelProgress) => {
  const perSimulation = level.answeredCount / level.simulationCount;
  return Math.max(level.simulationCount, Math.ceil(level.windowSize / perSimulation));
};

const levelConditions = (level: UserLevelProgress, missingThemes: number): Condition[] => [
  {
    label: 'Réussite',
    value: `${level.successRatePercent} %`,
    target: `objectif ${level.requiredSuccessRate} %`,
    met: level.successRatePercent >= level.requiredSuccessRate,
  },
  {
    label: 'Simulations',
    value: String(level.simulationCount),
    target: `sur ~${estimatedSimulationsNeeded(level)}`,
    met: level.answeredCount >= level.windowSize,
  },
  {
    label: 'Thèmes',
    value: String(level.categoryCount),
    target: `objectif ${level.requiredCategoryCount}`,
    met: missingThemes === 0,
  },
];

const ConditionTile = ({ condition }: { condition: Condition }) => (
  <div className={`min-w-0 rounded-xl px-2.5 py-2 sm:px-3 ${condition.met ? 'bg-success-soft' : 'bg-canvas-subtle'}`}>
    <p className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wide text-ink-muted sm:text-[11px]">
      {condition.met ? <Check className="h-3 w-3 shrink-0 text-success-strong" /> : <Circle className="h-2.5 w-2.5 shrink-0" />}
      <span className="truncate">{condition.label}</span>
    </p>
    <p className="mt-1 font-serif text-lg font-bold leading-none text-navy-900 sm:text-xl">{condition.value}</p>
    <p className="mt-1 truncate text-[10px] text-ink-secondary sm:text-[11px]">{condition.target}</p>
  </div>
);

const LevelConditions = ({ level, missingThemes, hasAnyAnswer, currentLabel, nextLabel }: {
  level: UserLevelProgress;
  missingThemes: number;
  hasAnyAnswer: boolean;
  currentLabel: string;
  nextLabel: string;
}): ReactNode => {
  if (!hasAnyAnswer) {
    return <p className="mt-3 text-xs text-ink-secondary sm:text-sm">Lance ta première simulation : ta progression s’affichera ici.</p>;
  }
  if (level.simulationCount === 0) {
    return <p className="mt-3 text-xs text-ink-secondary sm:text-sm">Réussis des simulations {currentLabel} pour avancer vers {nextLabel}.</p>;
  }
  return (
    <div className="mt-4">
      <p className="text-[11px] font-semibold text-ink-secondary sm:text-xs">Pour passer {nextLabel}</p>
      <div className="mt-2 grid grid-cols-3 gap-2 sm:gap-3">
        {levelConditions(level, missingThemes).map((condition) => (
          <ConditionTile key={condition.label} condition={condition} />
        ))}
      </div>
    </div>
  );
};

export const UserDashboardLevel = ({ level, loading, error, stats, statsLoading, statsError, onStartAtLevel }: Props) => {
  // En cas d'erreur, la carte n'est pas affichée.
  if (error) return null;

  const currentLabel = level ? DIFFICULTY_LABELS[level.currentLevel] ?? level.currentLevel : 'Junior';
  const nextLabel = level?.nextLevel ? DIFFICULTY_LABELS[level.nextLevel] ?? level.nextLevel : null;

  const correctAnswers = level ? Math.round((level.successRatePercent * level.answeredCount) / 100) : 0;
  const requiredAnswers = level ? Math.ceil((level.requiredSuccessRate * level.windowSize) / 100) : 0;
  const missingThemes = level ? Math.max(0, level.requiredCategoryCount - level.categoryCount) : 0;
  const answerProgress = requiredAnswers > 0 ? (correctAnswers * 100) / requiredAnswers : 0;
  const windowProgress = level && level.windowSize > 0 ? (level.answeredCount * 100) / level.windowSize : 0;
  const rawProgress = clamped(Math.round(Math.min(answerProgress, windowProgress)));
  const progressPercent = missingThemes > 0 ? Math.min(rawProgress, MISSING_THEMES_PROGRESS_CAP) : rawProgress;
  const goalReached = progressPercent >= FULL_PROGRESS && missingThemes === 0;
  const hasAnyAnswer = !!stats && stats.totalAnswers > 0;

  return (
    <div className={`${panelCard} flex h-full flex-col p-4 sm:p-6`}>
      <div className="flex flex-wrap items-center justify-between gap-2 sm:gap-3">
        <div className="flex min-w-0 items-center gap-2">
          <h2 className="shrink-0 whitespace-nowrap font-serif text-base font-bold text-ink sm:text-xl">
            Ma progression
          </h2>
          {level && (
            <span className="hidden md:inline-flex">
              <LevelRankTag level={level.currentLevel} />
            </span>
          )}
        </div>
        {level && !loading && (
          <Badge variant="navy" size="sm" className="shrink-0 whitespace-nowrap">
            <span className="text-[10px] sm:text-[11px]">
              {nextLabel ? `${currentLabel} → ${nextLabel}` : currentLabel}
            </span>
          </Badge>
        )}
      </div>

      {loading || !level ? (
        <SkeletonLines label="Chargement de ta progression…" rows={3} className="mt-4" />
      ) : !nextLabel ? (
        <p className="mt-4 text-sm text-ink-secondary">Niveau {currentLabel} atteint.</p>
      ) : (
        <>
          <div className="mt-4 flex items-end justify-between gap-3">
            <p className="shrink-0 whitespace-nowrap font-serif text-4xl font-bold leading-none text-navy-900 sm:text-5xl">
              {progressPercent} %
            </p>
            <p className="min-w-0 text-right text-[11px] leading-snug text-ink-secondary sm:text-sm">
              vers le niveau {nextLabel}
            </p>
          </div>

          <div className="mt-4 h-1.5 overflow-hidden rounded-full bg-canvas-subtle">
            <div
              className={`h-full rounded-full transition-all duration-300 ease-out ${goalReached ? 'bg-success' : 'bg-brand'}`}
              style={{ width: `${progressPercent}%` }}
            />
          </div>

          <LevelConditions
            level={level}
            missingThemes={missingThemes}
            hasAnyAnswer={hasAnyAnswer}
            currentLabel={currentLabel}
            nextLabel={nextLabel}
          />
        </>
      )}

      <div className="mt-4 border-t border-border-subtle pt-3 sm:mt-5">
        {statsLoading ? (
          <SkeletonLines label="Chargement de tes statistiques…" rows={2} />
        ) : statsError ? (
          <p className="text-sm text-ink-muted">La progression n’est pas disponible pour le moment.</p>
        ) : !stats || stats.totalAnswers === 0 ? (
          <p className="text-sm text-ink-muted">Aucune réponse enregistrée pour l’instant. Lance une simulation pour démarrer ton suivi.</p>
        ) : (
          <div className="grid grid-cols-3 gap-3 sm:gap-8">
            <Kpi value={String(stats.completedSimulations)} label="Simulations" />
            <Kpi
              value={stats.averageSuccessRate != null ? `${Math.round(stats.averageSuccessRate)}%` : '—'}
              label="Score moyen"
            />
            <Kpi
              value={stats.bestSuccessRate != null ? `${Math.round(stats.bestSuccessRate)}%` : '—'}
              label="Meilleur score"
            />
          </div>
        )}
      </div>

      {level && nextLabel && !loading && (
        <div className="mt-4 sm:mt-auto sm:flex sm:justify-end sm:pt-4">
          <Button
            type="button"
            variant="primary"
            onClick={() => onStartAtLevel(level.currentLevel)}
            rightIcon={<ArrowRight className="h-4 w-4" />}
            className="w-full justify-center sm:w-auto"
          >
            S’entraîner en {currentLabel}
          </Button>
        </div>
      )}
    </div>
  );
};
