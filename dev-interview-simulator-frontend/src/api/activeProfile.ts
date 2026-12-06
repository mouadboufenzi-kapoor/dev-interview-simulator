import type { Profile } from './profileApi';

export const DEFAULT_PROFILE_CODE = 'DEVELOPER';
const ACTIVE_PROFILE_STORAGE_KEY = 'active_profile_code';

export interface ActiveProfile {
  id?: number;
  code: string;
  name: string;
  description: string;
  available: boolean;
  announced: boolean;
}

export const FALLBACK_PROFILE: ActiveProfile = {
  code: DEFAULT_PROFILE_CODE,
  name: 'Développeur',
  description: '',
  available: true,
  announced: false,
};

export const readStoredProfileCode = (): string | null => {
  try {
    return localStorage.getItem(ACTIVE_PROFILE_STORAGE_KEY);
  } catch {
    return null;
  }
};

export const writeStoredProfileCode = (code: string): void => {
  try {
    localStorage.setItem(ACTIVE_PROFILE_STORAGE_KEY, code);
  } catch {
    return;
  }
};

export const profileStorageKey = (baseKey: string, profileCode: string): string =>
  profileCode === DEFAULT_PROFILE_CODE ? baseKey : `${baseKey}:${profileCode}`;

export const findProfileByCode = (profiles: Profile[], code: string | null): Profile | null =>
  profiles.find((profile) => profile.code === code)
    ?? profiles.find((profile) => profile.code === DEFAULT_PROFILE_CODE)
    ?? profiles[0]
    ?? null;
