import { useCallback, useEffect, useState } from 'react';
import { LaboboAvatar, type Gaze } from './LaboboAvatar';
import { WakeupGame } from './WakeupGame';

const SPLASH_STARTED_AT = performance.now();
const MIN_DISPLAY_MS = 1500;
const FADE_OUT_MS = 350;
const FADE_IN_WINDOW_MS = 200;
const RING_TURN_MS = 1800;
const RING_HEAD_OFFSET_RAD = (300 / 360) * Math.PI * 2;
const WORD_DURATION_MS = 1400;
const SLOW_SERVER_MS = 12000;
const MAX_DISPLAY_MS = 45000;
const SPLASH_WORDS = ['Labobo se réveille…', 'Préparation des profils…', 'On y est presque…'];
const SLOW_SERVER_MESSAGE = 'Le serveur démarre, ça peut prendre quelques secondes…';
const GAME_INVITE = 'Jusqu\'à une minute. En attendant, essaie de me battre au morpion.';
const READY_MESSAGE = 'Termine ta partie ou entre quand tu veux.';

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
  const [played, setPlayed] = useState(false);
  const [dismissed, setDismissed] = useState(false);
  const markPlayed = useCallback(() => setPlayed(true), []);
  const ready = !visible && elapsed >= MIN_DISPLAY_MS;
  const active = !dismissed && (played || (!ready && elapsed < MAX_DISPLAY_MS));
  const showGame = played || (visible && elapsed >= SLOW_SERVER_MS);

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

  if (showGame) {
    return (
      <div
        className={`app-splash ${fadeIn ? 'app-splash-enter' : ''} fixed inset-0 z-[100] flex flex-col items-center overflow-y-auto bg-canvas px-5 py-8 [justify-content:safe_center] ${leaving ? 'app-splash-leaving' : ''}`}
      >
        <div className="flex w-full max-w-[340px] items-center gap-3">
          <div className="relative flex h-16 w-16 shrink-0 items-center justify-center">
            {!ready && (
              <div
                className="app-splash-ring absolute inset-0 rounded-full"
                style={{ animationDelay: `-${elapsed % RING_TURN_MS}ms` }}
                aria-hidden="true"
              />
            )}
            <div className="absolute inset-[5px] rounded-full bg-canvas" aria-hidden="true" />
            <LaboboAvatar size={40} gaze={gaze} className="relative" />
          </div>
          <div role="status" aria-live="polite" className="min-w-0 text-left">
            <p className="font-serif text-[18px] font-bold leading-tight text-text">
              {ready ? 'Le site est prêt ✅' : 'Le serveur s\'allume…'}
            </p>
            <p className="mt-0.5 text-[13px] leading-snug text-muted">
              {ready ? READY_MESSAGE : GAME_INVITE}
            </p>
          </div>
        </div>
        <div className="mt-6 w-full max-w-[340px]">
          <WakeupGame onFirstMove={markPlayed} />
        </div>
        <div className="mt-6 w-full max-w-[340px]">
          {ready ? (
            <button
              type="button"
              onClick={() => setDismissed(true)}
              className="w-full cursor-pointer border-2 border-border bg-brand px-4 py-3 text-[15px] font-bold text-cta-text shadow-[4px_4px_0_var(--color-accent)] transition-transform hover:-translate-y-0.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
            >
              Entrer sur InterviewLab →
            </button>
          ) : (
            elapsed >= MAX_DISPLAY_MS && (
              <button
                type="button"
                onClick={() => setDismissed(true)}
                className="w-full cursor-pointer text-[13px] font-semibold text-muted underline"
              >
                Entrer sans attendre
              </button>
            )
          )}
        </div>
      </div>
    );
  }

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
