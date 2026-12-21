import type { DifficultyLevel, QuestionSummary } from '../types';
import { LEVEL_LABELS, type EstimatedLevel } from './levelEstimation';

export const ADVANCED_TO_CONFIRM_LABEL = 'Avancé à confirmer';

const BEGINNER_INDEX = 0;
const JUNIOR_INDEX = 1;
const JUNIOR_INTERMEDIATE_INDEX = 2;
const INTERMEDIATE_INDEX = 3;

const PASS_RATE = 50;
const FULL_RATE = 100;
const ADVANCED_PARTIAL_RATE = 33;
const ADVANCED_CONFIRM_RATE = 66;
const MIN_OVERALL_RATE_ABOVE_JUNIOR = 50;

const FALLBACK_INTERMEDIATE_RATE = 65;
const FALLBACK_JUNIOR_INTERMEDIATE_RATE = 50;
const FALLBACK_JUNIOR_RATE = 34;

interface LevelRate {
  total: number;
  rate: number;
}

const rateFor = (questions: QuestionSummary[], difficulty: DifficultyLevel): LevelRate => {
  const scoped = questions.filter((question) => question.difficulty === difficulty);
  const correct = scoped.filter((question) => question.isCorrect).length;
  return {
    total: scoped.length,
    rate: scoped.length > 0 ? (correct * 100) / scoped.length : 0,
  };
};

const levelAt = (index: number, advancedToConfirm = false): EstimatedLevel => ({
  index,
  label: advancedToConfirm ? ADVANCED_TO_CONFIRM_LABEL : LEVEL_LABELS[index],
  provisional: true,
  advancedToConfirm,
});

const passes = (level: LevelRate, threshold: number) => level.total > 0 && level.rate >= threshold;

const overallRate = (questions: QuestionSummary[]): number =>
  (questions.filter((question) => question.isCorrect).length * 100) / questions.length;

const indexFromOverallRate = (questions: QuestionSummary[]): number => {
  const rate = overallRate(questions);
  if (rate >= FALLBACK_INTERMEDIATE_RATE) return INTERMEDIATE_INDEX;
  if (rate >= FALLBACK_JUNIOR_INTERMEDIATE_RATE) return JUNIOR_INTERMEDIATE_INDEX;
  return rate >= FALLBACK_JUNIOR_RATE ? JUNIOR_INDEX : BEGINNER_INDEX;
};

export const estimatePlacementLevel = (questions: QuestionSummary[]): EstimatedLevel | null => {
  if (questions.length === 0) return null;
  if (!questions.some((question) => question.difficulty)) {
    return levelAt(indexFromOverallRate(questions));
  }

  const junior = rateFor(questions, 'JUNIOR');
  const intermediate = rateFor(questions, 'INTERMEDIATE');
  const advanced = rateFor(questions, 'ADVANCED');

  const overallOk = overallRate(questions) >= MIN_OVERALL_RATE_ABOVE_JUNIOR;

  if (overallOk && passes(intermediate, FULL_RATE)) {
    if (passes(advanced, ADVANCED_CONFIRM_RATE)) return levelAt(INTERMEDIATE_INDEX, true);
    if (passes(advanced, ADVANCED_PARTIAL_RATE)) return levelAt(INTERMEDIATE_INDEX);
  }
  if (overallOk && passes(intermediate, PASS_RATE)) return levelAt(JUNIOR_INTERMEDIATE_INDEX);
  if ([junior, intermediate, advanced].some((level) => passes(level, PASS_RATE))) return levelAt(JUNIOR_INDEX);
  return levelAt(BEGINNER_INDEX);
};

export const placementNextDifficulty = (level: EstimatedLevel | null): DifficultyLevel => {
  if (level?.advancedToConfirm) return 'ADVANCED';
  if (level && level.index >= JUNIOR_INTERMEDIATE_INDEX) return 'INTERMEDIATE';
  return 'JUNIOR';
};

export const placementTargetLabel = (level: EstimatedLevel | null): string => {
  const difficulty = placementNextDifficulty(level);
  if (difficulty === 'ADVANCED') return 'Avancé';
  return difficulty === 'INTERMEDIATE' ? 'Intermédiaire' : 'Junior';
};
