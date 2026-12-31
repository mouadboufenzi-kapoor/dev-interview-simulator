import type { AdminProfileStats } from '../api/adminApi';

const PREFIX = 'interviewlab:admin-seen:';

const read = <T,>(key: string): T | null => {
  try {
    const raw = localStorage.getItem(PREFIX + key);
    return raw ? (JSON.parse(raw) as T) : null;
  } catch {
    return null;
  }
};

const write = (key: string, value: unknown) => {
  try {
    localStorage.setItem(PREFIX + key, JSON.stringify(value));
  } catch {
    return;
  }
};

export type Deltas = Record<string, number>;

export const takeDeltas = (key: string, values: Record<string, number>): Deltas => {
  const previous = read<Record<string, number>>(key);
  write(key, values);
  if (!previous) return {};
  const deltas: Deltas = {};
  for (const [name, value] of Object.entries(values)) {
    const before = previous[name];
    if (typeof before === 'number' && value > before) deltas[name] = value - before;
  }
  return deltas;
};

export const takeLastSeenId = (key: string, maxId: number): number | null => {
  const previous = read<number>(key);
  if (previous == null || maxId > previous) write(key, maxId);
  return previous;
};

const PROFILE_DELTA_COLUMNS = ['totalSimulations', 'completedSimulations', 'placementSimulations'] as const;

export const profileDeltaValues = (rows: AdminProfileStats[]): Record<string, number> =>
  Object.fromEntries(
    rows.flatMap((row) => PROFILE_DELTA_COLUMNS.map((column) => [`${row.profileId}:${column}`, row[column]]))
  );
