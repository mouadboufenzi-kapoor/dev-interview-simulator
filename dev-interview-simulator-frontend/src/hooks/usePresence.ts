import { useEffect, useState } from 'react';

const EXIT_ANIMATION_MS = 180;

export interface Presence {
  mounted: boolean;
  leaving: boolean;
}

export const usePresence = (open: boolean): Presence => {
  const [mounted, setMounted] = useState(open);
  const [previousOpen, setPreviousOpen] = useState(open);

  if (open !== previousOpen) {
    setPreviousOpen(open);
    if (open) setMounted(true);
  }

  useEffect(() => {
    if (open || !mounted) return;
    const timer = window.setTimeout(() => setMounted(false), EXIT_ANIMATION_MS);
    return () => window.clearTimeout(timer);
  }, [open, mounted]);

  return { mounted, leaving: mounted && !open };
};

export const backdropAnimation = (leaving: boolean): string =>
  leaving ? 'popup-backdrop-leaving pointer-events-none' : 'popup-backdrop';

export const panelAnimation = (leaving: boolean): string =>
  leaving ? 'popup-panel-leaving pointer-events-none' : 'popup-panel';
