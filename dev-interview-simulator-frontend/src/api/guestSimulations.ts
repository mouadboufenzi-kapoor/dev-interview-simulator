import type { SimulationResponse } from '../types';
import { profileStorageKey } from './activeProfile';

const BASE_STORAGE_KEY = 'guest_simulations';
const BASE_COMPLETED_KEY = 'guest_test_completed';
const MAX_AGE_MS = 30 * 24 * 60 * 60 * 1000;

export interface StoredGuestSimulation {
  simulationId: number;
  guestAccessToken: string;
  createdAt: string;
}

const isStoredGuestSimulation = (value: unknown): value is StoredGuestSimulation => {
  if (!value || typeof value !== 'object') return false;
  const entry = value as Record<string, unknown>;
  return typeof entry.simulationId === 'number'
    && Number.isFinite(entry.simulationId)
    && typeof entry.guestAccessToken === 'string'
    && entry.guestAccessToken.trim() !== ''
    && typeof entry.createdAt === 'string';
};

const readEntries = (profileCode: string): StoredGuestSimulation[] => {
  try {
    const raw = localStorage.getItem(profileStorageKey(BASE_STORAGE_KEY, profileCode));
    if (!raw) return [];
    const parsed: unknown = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter(isStoredGuestSimulation) : [];
  } catch (error) {
    console.error('Lecture des simulations invité impossible', error);
    return [];
  }
};

const isRecent = (entry: StoredGuestSimulation): boolean => {
  const createdAt = Date.parse(entry.createdAt);
  return Number.isFinite(createdAt) && Date.now() - createdAt <= MAX_AGE_MS;
};

const writeEntries = (entries: StoredGuestSimulation[], profileCode: string): void => {
  try {
    localStorage.setItem(
      profileStorageKey(BASE_STORAGE_KEY, profileCode),
      JSON.stringify(entries)
    );
  } catch (error) {
    console.error('Écriture des simulations invité impossible', error);
  }
};

export const pruneGuestSimulations = (profileCode: string): StoredGuestSimulation[] => {
  const recent = readEntries(profileCode).filter(isRecent);
  writeEntries(recent, profileCode);
  return recent;
};

export const saveGuestSimulation = (
  simulation: SimulationResponse,
  profileCode: string
): void => {
  const { guestAccessToken } = simulation;
  if (!guestAccessToken) return;
  const entries = pruneGuestSimulations(profileCode).filter(
    (entry) => entry.simulationId !== simulation.id
      && entry.guestAccessToken !== guestAccessToken
  );
  entries.push({
    simulationId: simulation.id,
    guestAccessToken,
    createdAt: new Date().toISOString(),
  });
  writeEntries(entries, profileCode);
};

export const readGuestSimulationTokens = (profileCode: string): string[] =>
  pruneGuestSimulations(profileCode).map((entry) => entry.guestAccessToken);

export const markGuestTestCompleted = (profileCode: string): void => {
  try {
    localStorage.setItem(profileStorageKey(BASE_COMPLETED_KEY, profileCode), 'true');
  } catch (error) {
    console.error('Enregistrement du test invité terminé impossible', error);
  }
};

export const hasCompletedGuestTest = (profileCode: string): boolean => {
  try {
    return localStorage.getItem(profileStorageKey(BASE_COMPLETED_KEY, profileCode)) === 'true';
  } catch (error) {
    console.error('Lecture du test invité terminé impossible', error);
    return false;
  }
};

export const clearGuestSimulations = (profileCode: string): void => {
  try {
    localStorage.removeItem(profileStorageKey(BASE_STORAGE_KEY, profileCode));
    localStorage.removeItem(profileStorageKey(BASE_COMPLETED_KEY, profileCode));
  } catch (error) {
    console.error('Suppression des simulations invité impossible', error);
  }
};
