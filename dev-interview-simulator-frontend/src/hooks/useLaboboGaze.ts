import { useEffect, useState, type RefObject } from 'react';
import type { Gaze } from '../components/LaboboAvatar';

const FINE_POINTER_QUERY = '(pointer: fine)';
const REDUCED_MOTION_QUERY = '(prefers-reduced-motion: reduce)';
const GAZE_DISTANCE_PX = 260;
const LOOK_AROUND_INTERVAL_MS = 2600;
const TOUCH_GAZES: Gaze[] = [
  { x: -1, y: 0 },
  { x: -0.7, y: -0.6 },
  { x: -1, y: 0.4 },
  { x: 0, y: 0 },
  { x: -0.4, y: 0.8 },
];

const clamp = (value: number): number => Math.max(-1, Math.min(1, value));

const gazeTowards = (element: HTMLElement, pointerX: number, pointerY: number): Gaze => {
  const box = element.getBoundingClientRect();
  const dx = pointerX - (box.left + box.width / 2);
  const dy = pointerY - (box.top + box.height / 2);
  return { x: clamp(dx / GAZE_DISTANCE_PX), y: clamp(dy / GAZE_DISTANCE_PX) };
};

const followPointer = (target: RefObject<HTMLElement | null>, setGaze: (gaze: Gaze) => void) => {
  let frame = 0;
  const onMove = (event: PointerEvent) => {
    cancelAnimationFrame(frame);
    frame = requestAnimationFrame(() => {
      if (target.current) {
        setGaze(gazeTowards(target.current, event.clientX, event.clientY));
      }
    });
  };
  window.addEventListener('pointermove', onMove, { passive: true });
  return () => {
    cancelAnimationFrame(frame);
    window.removeEventListener('pointermove', onMove);
  };
};

const lookAround = (setGaze: (gaze: Gaze) => void) => {
  let index = 0;
  const timer = window.setInterval(() => {
    index = (index + 1) % TOUCH_GAZES.length;
    setGaze(TOUCH_GAZES[index]);
  }, LOOK_AROUND_INTERVAL_MS);
  return () => window.clearInterval(timer);
};

export const useLaboboGaze = (target: RefObject<HTMLElement | null>, active: boolean): Gaze => {
  const [gaze, setGaze] = useState<Gaze>(TOUCH_GAZES[0]);

  useEffect(() => {
    if (!active || window.matchMedia(REDUCED_MOTION_QUERY).matches) {
      return undefined;
    }
    return window.matchMedia(FINE_POINTER_QUERY).matches
      ? followPointer(target, setGaze)
      : lookAround(setGaze);
  }, [active, target]);

  return gaze;
};
