const DEFAULT_PROFILE_CODE = 'DEVELOPER';

let activeProfileCode: string | null = null;

export const setActiveProfileCode = (code: string | null): void => {
  activeProfileCode = code;
};

export const profileScopedKey = (baseKey: string): string => {
  if (!activeProfileCode || activeProfileCode === DEFAULT_PROFILE_CODE) {
    return baseKey;
  }
  return `${baseKey}:${activeProfileCode}`;
};
