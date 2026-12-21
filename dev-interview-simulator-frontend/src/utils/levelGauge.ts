import type { EstimatedLevel } from './levelEstimation';
import { AT_LEVEL_RATE, STRONG_RATE } from './levelEstimation';
import { ADVANCED_TO_CONFIRM_LABEL } from './placementLevel';

export type GaugeZone = 'junior' | 'confirmed' | 'senior';

export interface GaugeLevel {
  position: number;
  label: string;
}

const LEVEL_POSITIONS: readonly number[] = [10, 25, 45, 62, 85];
const ADVANCED_TO_CONFIRM_POSITION = 74;
const SENIOR_INDEX = 4;

const ZONE_LABELS: Record<GaugeZone, string> = {
  junior: 'Junior',
  confirmed: 'Confirmé',
  senior: 'Senior',
};

const zoneOf = (position: number): GaugeZone =>
  position <= 33 ? 'junior' : position <= 66 ? 'confirmed' : 'senior';

export const maxLevelIndexForRate = (rate: number): number => {
  if (rate >= STRONG_RATE) return 4;
  return rate >= AT_LEVEL_RATE ? 3 : 1;
};

export const toGaugeLevel = (level: EstimatedLevel): GaugeLevel => {
  if (level.advancedToConfirm) {
    return { position: ADVANCED_TO_CONFIRM_POSITION, label: ADVANCED_TO_CONFIRM_LABEL };
  }
  const raw = LEVEL_POSITIONS[level.index] ?? 10;
  const position = Math.min(97, Math.max(3, raw));

  return { position, label: level.index >= SENIOR_INDEX ? ZONE_LABELS[zoneOf(position)] : level.label };
};
