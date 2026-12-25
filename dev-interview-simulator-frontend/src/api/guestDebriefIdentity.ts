const GUEST_ID_KEY = 'assistant_guest_id';

const generateGuestId = (): string => {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `guest-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
};

export const readGuestId = (): string => {
  try {
    const stored = localStorage.getItem(GUEST_ID_KEY);
    if (stored) return stored;
    const generated = generateGuestId();
    localStorage.setItem(GUEST_ID_KEY, generated);
    return generated;
  } catch (error) {
    console.error('Identifiant invité non persistant', error);
    return generateGuestId();
  }
};
