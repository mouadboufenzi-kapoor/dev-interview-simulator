import type { ReactNode } from 'react';
import { ArrowRight } from 'lucide-react';
import { panelCard } from '../styles/ui';
import type { DifficultyLevel, UserLevelProgress } from '../types';
import type { UserStats } from '../api/userStatsApi';
import { DIFFICULTY_LABELS } from '../utils/resultAnalysis';
import { Badge } from './common/Badge';
import { Button } from './common/Button';
import { LevelRankTag } from './LevelRankTag';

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

interface HintInput {
  hasAnyAnswer: boolean;
  level: UserLevelProgress;
  correctAnswers: number;
  missingThemes: number;
  currentLabel: string;
  nextLabel: string;
}

const simulationsToFillWindow = (level: UserLevelProgress) => {
  const perSimulation = level.answeredCount / level.simulationCount;
  return Math.max(1, Math.ceil((level.windowSize - level.answeredCount) / perSimulation));
};

const Num = ({ children }: { children: ReactNode }) => (
  <strong className="font-semibold text-navy-900">{children}</strong>
);

const plural = (count: number) => (count > 1 ? 's' : '');

const goalLine = (level: UserLevelProgress, missingThemes: number, nextLabel: string): ReactNode => {
  const themes = missingThemes > 0
    ? <> Pratique aussi <Num>{missingThemes}</Num> thème{plural(missingThemes)} de plus.</>
    : null;
  if (level.successRatePercent < level.requiredSuccessRate) {
    return <>Pour passer {nextLabel}, vise au moins <Num>{level.requiredSuccessRate} %</Num> de bonnes réponses.{themes}</>;
  }
  if (level.answeredCount < level.windowSize) {
    const simulations = simulationsToFillWindow(level);
    return <>Bon rythme : encore environ <Num>{simulations}</Num> simulation{plural(simulations)} pour passer {nextLabel}.{themes}</>;
  }
  return themes ?? <>Objectif atteint pour passer {nextLabel}.</>;
};

const progressHint = ({ hasAnyAnswer, level, correctAnswers, missingThemes, currentLabel, nextLabel }: HintInput): ReactNode => {
  if (!hasAnyAnswer) return `Lance ta première simulation : ta progression vers le niveau ${nextLabel} s’affichera ici.`;
  if (level.simulationCount === 0) return `Pour passer ${nextLabel}, réussis des simulations de niveau ${currentLabel}.`;
  return (
    <>
      <Num>{correctAnswers}</Num> bonne{plural(correctAnswers)} réponse{plural(correctAnswers)} sur{' '}
      {level.simulationCount > 1 ? 'les' : 'la'} <Num>{level.simulationCount}</Num> dernière{plural(level.simulationCount)}{' '}
      simulation{plural(level.simulationCount)}{' '}
      {currentLabel} (<Num>{level.successRatePercent} %</Num>).
      <br />
      {goalLine(level, missingThemes, nextLabel)}
    </>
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
    <div className={`${panelCard} p-4 sm:p-6`}>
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
        <div className="mt-4 rounded-xl border border-dashed border-border bg-surface-elevated p-4 text-sm text-ink-muted">
          Chargement de ta progression...
        </div>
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

          <p className="mt-2 text-xs leading-relaxed text-ink-secondary sm:text-sm">
            {progressHint({ hasAnyAnswer, level, correctAnswers, missingThemes, currentLabel, nextLabel })}
          </p>
        </>
      )}

      <div className="mt-4 border-t border-border-subtle pt-3 sm:mt-5">
        {statsLoading ? (
          <p className="text-sm text-ink-muted">Chargement de ta progression...</p>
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
        <div className="mt-4 sm:flex sm:justify-end">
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
