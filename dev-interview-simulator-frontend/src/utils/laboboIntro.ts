import type { DebriefNextSimulation, DifficultyLevel, StartSimulationRequest } from '../types';
import type { PlacementLevel } from './placementLevel';

const LABOBO_INTRO_STORAGE_PREFIX = 'labobo-intro-seen:';
const LABOBO_DEBRIEFED_STORAGE_KEY = 'labobo-debriefed';
export const LABOBO_OPEN_EVENT = 'labobo:open';
export const LABOBO_DEBRIEF_EVENT = 'labobo:debrief';
export const LABOBO_SIGNUP_EVENT = 'labobo:signup';
export const LABOBO_CONTINUE_PLACEMENT_EVENT = 'labobo:continue-placement';
export const LABOBO_START_SIMULATION_EVENT = 'labobo:start-simulation';
export const LABOBO_START_PLACEMENT_EVENT = 'labobo:start-placement';

export interface LaboboContinuePlacementDetail {
  simulationId: number;
}

export interface LaboboStartPlacementDetail {
  profileId?: number;
}

export interface LaboboStartSimulationDetail {
  simulationId?: number;
  simulation: StartSimulationRequest;
}

export interface LaboboDebriefSignal {
  simulationId: number;
  guestAccessToken: string | null;
  vibrate: boolean;
  estimatedLevel: PlacementLevel | null;
  nextPlacementLevel: DifficultyLevel | null;
}

let currentDebriefSignal: LaboboDebriefSignal | null = null;

export const announceLaboboDebrief = (signal: LaboboDebriefSignal): void => {
  currentDebriefSignal = signal;
  window.dispatchEvent(
    new CustomEvent<LaboboDebriefSignal | null>(LABOBO_DEBRIEF_EVENT, { detail: signal })
  );
};

export const withdrawLaboboDebrief = (): void => {
  currentDebriefSignal = null;
  window.dispatchEvent(
    new CustomEvent<LaboboDebriefSignal | null>(LABOBO_DEBRIEF_EVENT, { detail: null })
  );
};

export const getLaboboDebriefSignal = (): LaboboDebriefSignal | null => currentDebriefSignal;

const readDebriefedSimulations = (): number[] => {
  try {
    const stored = window.sessionStorage.getItem(LABOBO_DEBRIEFED_STORAGE_KEY);
    if (!stored) return [];
    const parsed: unknown = JSON.parse(stored);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((value): value is number => typeof value === 'number');
  } catch {
    return [];
  }
};

export const hasLaboboDebriefed = (simulationId: number): boolean =>
  readDebriefedSimulations().includes(simulationId);

export const hasAnyLaboboDebrief = (): boolean => readDebriefedSimulations().length > 0;

export const markLaboboDebriefed = (simulationId: number): void => {
  try {
    const current = readDebriefedSimulations();
    if (current.includes(simulationId)) return;
    window.sessionStorage.setItem(
      LABOBO_DEBRIEFED_STORAGE_KEY,
      JSON.stringify([...current, simulationId])
    );
  } catch {
    return;
  }
};

export const unmarkLaboboDebriefed = (simulationId: number): void => {
  try {
    const current = readDebriefedSimulations();
    if (!current.includes(simulationId)) return;
    window.sessionStorage.setItem(
      LABOBO_DEBRIEFED_STORAGE_KEY,
      JSON.stringify(current.filter((value) => value !== simulationId))
    );
  } catch {
    return;
  }
};

export const hasSeenLaboboIntro = (userId: number): boolean => {
  try {
    return window.localStorage.getItem(`${LABOBO_INTRO_STORAGE_PREFIX}${userId}`) === '1';
  } catch {
    return true;
  }
};

export const markLaboboIntroSeen = (userId: number): void => {
  try {
    window.localStorage.setItem(`${LABOBO_INTRO_STORAGE_PREFIX}${userId}`, '1');
  } catch {
    return;
  }
};

export const toStartSimulationRequest = (simulation: DebriefNextSimulation): StartSimulationRequest => {
  const request: StartSimulationRequest = { mode: simulation.mode };
  if (simulation.difficulty) request.difficulty = simulation.difficulty;
  if (simulation.profileId != null) request.profileId = simulation.profileId;
  if (simulation.categoryIds) request.categoryIds = simulation.categoryIds;
  if (simulation.skillIds) request.skillIds = simulation.skillIds;
  if (simulation.excludeChallengeIds) request.excludeChallengeIds = simulation.excludeChallengeIds;
  return request;
};
