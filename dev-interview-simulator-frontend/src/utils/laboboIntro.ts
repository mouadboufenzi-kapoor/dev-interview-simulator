const LABOBO_INTRO_STORAGE_PREFIX = 'labobo-intro-seen:';
export const LABOBO_OPEN_EVENT = 'labobo:open';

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
