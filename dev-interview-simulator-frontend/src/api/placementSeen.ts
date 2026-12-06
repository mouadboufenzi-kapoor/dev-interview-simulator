import { profileStorageKey } from './activeProfile';

const BASE_KEY = 'placement_seen_challenge_ids';

const readIds = (profileCode: string): number[] => {
  try {
    const raw = localStorage.getItem(profileStorageKey(BASE_KEY, profileCode));
    const parsed: unknown = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed)
      ? [...new Set(parsed.filter((value): value is number =>
          typeof value === 'number' && Number.isInteger(value) && value > 0))]
      : [];
  } catch {
    return [];
  }
};

export const readPlacementSeenChallengeIds = (profileCode: string): number[] =>
  readIds(profileCode);

export const savePlacementSeenChallengeIds = (
  challengeIds: number[],
  profileCode: string
): void => {
  const next = [...new Set([...readIds(profileCode), ...challengeIds])]
    .filter((id) => Number.isInteger(id) && id > 0);
  try {
    localStorage.setItem(
      profileStorageKey(BASE_KEY, profileCode),
      JSON.stringify(next.slice(-100))
    );
  } catch {
    // Le placement reste fonctionnel si le stockage local est indisponible.
  }
};
