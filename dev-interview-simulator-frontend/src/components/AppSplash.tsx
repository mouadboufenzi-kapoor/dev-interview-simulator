import { useEffect, useState } from 'react';
import { LaboboAvatar, type Gaze } from './LaboboAvatar';

const SPLASH_STARTED_AT = performance.now();
const MIN_DISPLAY_MS = 1500;
const FADE_OUT_MS = 350;
const FADE_IN_WINDOW_MS = 200;
const RING_TURN_MS = 1800;
const RING_HEAD_OFFSET_RAD = (300 / 360) * Math.PI * 2;
const WORD_DURATION_MS = 1400;
const SLOW_SERVER_MS = 6000;
const MAX_DISPLAY_MS = 45000;
const SPLASH_WORDS = ['Labobo se réveille…', 'Préparation des profils…', 'On y est presque…'];
const SLOW_SERVER_MESSAGE = 'Le serveur démarre, ça peut prendre quelques secondes…';

const elapsedSinceStart = () => performance.now() - SPLASH_STARTED_AT;

const prefersReducedMotion = () =>
  typeof window !== 'undefined'
  && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

type AppSplashProps = {
  visible: boolean;
};

export const AppSplash = ({ visible }: AppSplashProps) => {
  const [elapsed, setElapsed] = useState(elapsedSinceStart);
  const [leaving, setLeaving] = useState(false);
  const [gone, setGone] = useState(false);
  const [fadeIn] = useState(() => elapsedSinceStart() < FADE_IN_WINDOW_MS);
  const active = (visible || elapsed < MIN_DISPLAY_MS) && elapsed < MAX_DISPLAY_MS;

  useEffect(() => {
    if (gone || leaving) return;
    let frame = 0;
    const tick = () => {
      setElapsed(elapsedSinceStart());
      frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [gone, leaving]);

  useEffect(() => {
    if (active || gone) return;
    const leaveTimer = window.setTimeout(() => setLeaving(true), 0);
    const goneTimer = window.setTimeout(() => setGone(true), FADE_OUT_MS);
    return () => {
      window.clearTimeout(leaveTimer);
      window.clearTimeout(goneTimer);
    };
  }, [active, gone]);

  if (gone) {
    return null;
  }

  const reducedMotion = prefersReducedMotion();
  const angle = ((elapsed % RING_TURN_MS) / RING_TURN_MS) * Math.PI * 2 + RING_HEAD_OFFSET_RAD;
  const gaze: Gaze = reducedMotion ? { x: 0, y: 0 } : { x: Math.sin(angle), y: -Math.cos(angle) };
  const message = elapsed >= SLOW_SERVER_MS
    ? SLOW_SERVER_MESSAGE
    : SPLASH_WORDS[Math.floor(elapsed / WORD_DURATION_MS) % SPLASH_WORDS.length];

  return (
    <div
      role="status"
      aria-live="polite"
      className={`app-splash ${fadeIn ? 'app-splash-enter' : ''} fixed inset-0 z-[100] flex flex-col items-center justify-center gap-6 bg-canvas px-6 ${leaving ? 'app-splash-leaving' : ''}`}
    >
      <div className="relative flex h-36 w-36 items-center justify-center">
        <div
          className="app-splash-ring absolute inset-0 rounded-full"
          style={{ animationDelay: `-${elapsed % RING_TURN_MS}ms` }}
          aria-hidden="true"
        />
        <div className="absolute inset-[7px] rounded-full bg-canvas" aria-hidden="true" />
        <LaboboAvatar size={76} gaze={gaze} className="relative" />
      </div>
      <p
        key={message}
        className="labobo-thinking-text app-splash-word max-w-xs text-center text-sm font-semibold md:text-base"
      >
        {message}
      </p>
    </div>
  );
};
