import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { CircleHelp, RotateCcw, Send, X } from 'lucide-react';
import { ASSISTANT_REPLIES, ASSISTANT_WELCOME, type AssistantReply } from '../content/landing';
import { useAssistantChat, type AssistantMessage } from '../hooks/useAssistantChat';
import { AssistantQuickReplies } from './AssistantQuickReplies';
import { LaboboAvatar } from './LaboboAvatar';
import {
  LABOBO_DEBRIEF_EVENT,
  LABOBO_OPEN_EVENT,
  getLaboboDebriefSignal,
  hasLaboboDebriefed,
  markLaboboDebriefed,
  unmarkLaboboDebriefed,
  type LaboboDebriefSignal,
} from '../utils/laboboIntro';
import { useLaboboGaze } from '../hooks/useLaboboGaze';
import { trackEvent } from '../api/events';

type FaqState = 'hidden' | 'visible' | 'leaving';

const CHIP_LEAVE_FALLBACK_MS = 200;
const PANEL_LEAVE_FALLBACK_MS = 260;
const MAX_MESSAGE_LENGTH = 300;
const LENGTH_WARNING_THRESHOLD = 240;

const TYPING_DOT_DELAYS = [
  '[animation-delay:0ms]',
  '[animation-delay:150ms]',
  '[animation-delay:300ms]',
] as const;

const ASSISTANT_BUBBLE_CLASS =
  'max-w-[90%] whitespace-pre-line rounded-2xl rounded-bl-md border border-border/30 bg-selected p-2.5 text-[13px] leading-[1.5] text-text md:p-3 md:text-[14px]';

const messageBubbleClass = (message: AssistantMessage): string => {
  if (message.from === 'user') {
    return 'ml-auto max-w-[85%] whitespace-pre-line rounded-2xl rounded-br-md border border-border/30 bg-brand px-2.5 py-1.5 text-[13px] leading-[1.5] text-card md:px-3 md:py-2 md:text-[14px]';
  }
  if (message.kind === 'error') {
    return 'max-w-[90%] whitespace-pre-line rounded-2xl rounded-bl-md border border-danger-border bg-danger-soft p-2.5 text-[13px] leading-[1.5] text-danger md:p-3 md:text-[14px]';
  }
  return ASSISTANT_BUBBLE_CLASS;
};

export const AssistantWidget = () => {
  const [open, setOpen] = useState(false);
  const [debriefSignal, setDebriefSignal] = useState<LaboboDebriefSignal | null>(() =>
    getLaboboDebriefSignal()
  );
  const [closing, setClosing] = useState(false);
  const [debriefStarting, setDebriefStarting] = useState(false);
  const debriefInFlightRef = useRef<number | null>(null);
  const closingTimerRef = useRef<number | null>(null);
  const [faqState, setFaqState] = useState<FaqState>('hidden');
  const [dismissedFallbackId, setDismissedFallbackId] = useState<string | null>(null);
  const [dismissedDebriefId, setDismissedDebriefId] = useState<number | null>(null);
  const [draft, setDraft] = useState('');
  const { messages, pending, streamingMessageId, send, startDebrief, answerLocally, reset } =
    useAssistantChat();
  const streaming = streamingMessageId !== null;
  const bubbleRef = useRef<HTMLButtonElement | null>(null);
  const wasOpenRef = useRef(false);
  const gaze = useLaboboGaze(bubbleRef, !open);

  useEffect(() => {
    const openFromOutside = () => {
      if (closingTimerRef.current !== null) window.clearTimeout(closingTimerRef.current);
      closingTimerRef.current = null;
      setClosing(false);
      setOpen(true);
    };
    window.addEventListener(LABOBO_OPEN_EVENT, openFromOutside);
    return () => window.removeEventListener(LABOBO_OPEN_EVENT, openFromOutside);
  }, []);

  useEffect(() => {
    const onDebrief = (event: Event) => {
      setDebriefSignal((event as CustomEvent<LaboboDebriefSignal | null>).detail ?? null);
    };
    window.addEventListener(LABOBO_DEBRIEF_EVENT, onDebrief);
    setDebriefSignal(getLaboboDebriefSignal());
    return () => window.removeEventListener(LABOBO_DEBRIEF_EVENT, onDebrief);
  }, []);

  useEffect(() => {
    if (open && !wasOpenRef.current) trackEvent('assistant_opened');
    wasOpenRef.current = open;
  }, [open]);
  const panelRef = useRef<HTMLDivElement | null>(null);
  const messagesRef = useRef<HTMLDivElement | null>(null);
  const faqButtonRef = useRef<HTMLButtonElement | null>(null);
  const faqLeaveTimerRef = useRef<number | null>(null);
  const lastAssistantMessage = [...messages].reverse().find((message) => message.from === 'assistant');
  const lastAssistantId = lastAssistantMessage?.id ?? null;
  const isFallback = lastAssistantMessage?.kind === 'fallback';
  const autoOpenFaq = isFallback && lastAssistantId !== dismissedFallbackId;
  const faqVisible = !pending && (faqState === 'visible' || autoOpenFaq);
  const faqRendered = faqVisible || faqState === 'leaving';
  const canSend = !pending && draft.trim().length > 0;
  const debriefAvailable =
    debriefSignal !== null && !hasLaboboDebriefed(debriefSignal.simulationId);
  const debriefAlert = debriefAvailable && debriefSignal?.vibrate === true;
  const showDebriefBubble =
    debriefAlert &&
    !open &&
    debriefSignal !== null &&
    dismissedDebriefId !== debriefSignal.simulationId;
  const showWelcome =
    messages[0]?.kind !== 'debrief' && !(debriefStarting && messages.length === 0);

  useEffect(() => {
    if (open) panelRef.current?.focus({ preventScroll: true });
  }, [open]);

  useEffect(() => {
    const container = messagesRef.current;
    if (!container) return;
    container.scrollTop = container.scrollHeight;
  }, [messages, pending, open, faqVisible]);

  useEffect(() => {
    return () => {
      if (faqLeaveTimerRef.current !== null) window.clearTimeout(faqLeaveTimerRef.current);
    };
  }, []);

  const clearFaqLeaveTimer = () => {
    if (faqLeaveTimerRef.current !== null) {
      window.clearTimeout(faqLeaveTimerRef.current);
      faqLeaveTimerRef.current = null;
    }
  };

  const finishFaqLeave = () => {
    clearFaqLeaveTimer();
    setFaqState('hidden');
  };

  const dismissFaq = () => {
    if (autoOpenFaq) setDismissedFallbackId(lastAssistantId);
  };

  const hideFaq = () => {
    if (!faqVisible) return;
    dismissFaq();
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      finishFaqLeave();
      return;
    }
    clearFaqLeaveTimer();
    setFaqState('leaving');
    faqLeaveTimerRef.current = window.setTimeout(() => {
      faqLeaveTimerRef.current = null;
      setFaqState('hidden');
    }, CHIP_LEAVE_FALLBACK_MS);
  };

  const showFaq = () => {
    clearFaqLeaveTimer();
    setFaqState('visible');
  };

  const finishClosing = () => {
    if (closingTimerRef.current !== null) window.clearTimeout(closingTimerRef.current);
    closingTimerRef.current = null;
    setClosing(false);
  };

  const closePanel = () => {
    if (!open) return;
    setOpen(false);
    setClosing(true);
    closingTimerRef.current = window.setTimeout(finishClosing, PANEL_LEAVE_FALLBACK_MS);
    bubbleRef.current?.focus({ preventScroll: true });
  };

  const openPanel = () => {
    finishClosing();
    setOpen(true);
  };

  const closeFaq = () => {
    hideFaq();
    faqButtonRef.current?.focus({ preventScroll: true });
  };

  const toggleFaq = () => {
    if (faqVisible) {
      hideFaq();
    } else {
      showFaq();
    }
  };

  const handleChipAnimationEnd = (event: React.AnimationEvent<HTMLDivElement>) => {
    if (faqState !== 'leaving' || event.animationName !== 'assistant-chip-out') return;
    finishFaqLeave();
  };

  const handleQuickReply = (reply: AssistantReply) => {
    trackEvent('assistant_quick_reply_clicked', { metadata: { replyId: reply.id } });
    answerLocally(reply.question, reply.answer);
    hideFaq();
  };

  const handleReset = () => {
    const debriefId = debriefInFlightRef.current;
    if (debriefId !== null) {
      debriefInFlightRef.current = null;
      setDebriefStarting(false);
      unmarkLaboboDebriefed(debriefId);
      const currentSignal = getLaboboDebriefSignal();
      if (currentSignal && currentSignal.simulationId === debriefId) setDebriefSignal(currentSignal);
    }
    clearFaqLeaveTimer();
    setFaqState('hidden');
    setDismissedFallbackId(null);
    reset();
  };

  const dismissDebriefBubble = () => {
    if (debriefSignal) setDismissedDebriefId(debriefSignal.simulationId);
  };

  const handleDebriefRequest = () => {
    const signal = debriefSignal;
    if (!signal || !debriefAvailable || pending) return;
    markLaboboDebriefed(signal.simulationId);
    setDebriefSignal(null);
    debriefInFlightRef.current = signal.simulationId;
    setDebriefStarting(true);
    trackEvent('debrief_requested', { simulationId: signal.simulationId });
    finishClosing();
    setOpen(true);
    void startDebrief(
      signal.simulationId,
      signal.guestAccessToken,
      signal.estimatedLevel,
      signal.nextPlacementLevel
    ).finally(() => {
      if (debriefInFlightRef.current !== signal.simulationId) return;
      debriefInFlightRef.current = null;
      setDebriefStarting(false);
    });
  };

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    const trimmed = draft.trim();
    if (!trimmed || pending) return;
    setDraft('');
    clearFaqLeaveTimer();
    setFaqState('hidden');
    dismissFaq();
    void send(trimmed);
  };

  return createPortal(
    <>
      {showDebriefBubble && (
        <div className="popup-panel fixed bottom-[136px] left-4 right-4 z-40 md:bottom-[148px] md:left-auto md:right-8 md:w-[260px]">
          <div className="relative rounded-[8px] border-2 border-border bg-cta-bg shadow-[4px_4px_0_var(--color-accent)] md:bg-card">
            <button
              type="button"
              onClick={handleDebriefRequest}
              disabled={pending}
              aria-label="Ouvrir le verdict de Labobo sur ta simulation"
              className="flex w-full flex-col gap-0.5 rounded-[6px] bg-transparent py-3 pl-3.5 pr-10 text-left transition-colors hover:bg-white/10 disabled:opacity-60 md:hover:bg-black/5"
            >
              <span className="text-[14px] font-bold leading-tight text-cta-text md:text-[16px] md:text-text">
                Ton verdict est prêt
              </span>
              <span className="text-[13px] leading-snug text-cta-text/80 md:text-[14px] md:text-muted">
                Labobo a un avis franc sur ta simulation
              </span>
            </button>
            <button
              type="button"
              onClick={dismissDebriefBubble}
              aria-label="Fermer la bulle du verdict"
              className="absolute right-1.5 top-1.5 flex h-7 w-7 items-center justify-center rounded-full bg-transparent text-cta-text/80 transition-colors hover:bg-white/10 hover:text-cta-text md:text-muted md:hover:bg-black/5 md:hover:text-text"
            >
              <X size={14} strokeWidth={2.5} aria-hidden="true" />
            </button>
            <span
              aria-hidden="true"
              className="absolute -bottom-[7px] right-4 h-3 w-3 rotate-45 border-b-2 border-r-2 border-border bg-cta-bg md:right-8 md:bg-card"
            />
          </div>
        </div>
      )}

      <button
        ref={bubbleRef}
        type="button"
        onClick={() => {
          if (open) {
            closePanel();
          } else if (showDebriefBubble) {
            handleDebriefRequest();
          } else {
            openPanel();
          }
        }}
        aria-label="Ouvrir Coach Labobo, l'assistant InterviewLab"
        aria-expanded={open}
        className={`assistant-bubble fixed bottom-[68px] -right-3 z-40 flex h-[64px] w-[64px] items-center justify-center motion-reduce:animate-none md:right-8 md:animate-none${showDebriefBubble ? ' labobo-debrief-vibrate' : ''}`}
      >
        <LaboboAvatar size={64} gaze={gaze} className="labobo-launcher" />
      </button>

      {(open || closing) && (
        <div
          aria-hidden="true"
          className={`assistant-backdrop${closing ? ' assistant-backdrop-leaving' : ''} pointer-events-none fixed inset-0 z-[35] bg-black/5 backdrop-blur-[2px] md:hidden`}
        />
      )}

      {(open || closing) && (
        <div
          ref={panelRef}
          role="dialog"
          aria-label="Labobo, l'assistant InterviewLab"
          tabIndex={-1}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              event.preventDefault();
              if (faqVisible) {
                closeFaq();
              } else {
                closePanel();
              }
            }
          }}
          onAnimationEnd={(event) => {
            if (closing && event.target === event.currentTarget) finishClosing();
          }}
          className={`assistant-panel${closing ? ' assistant-panel-leaving pointer-events-none' : ''} fixed bottom-[138px] left-4 right-4 z-40 flex h-[70vh] max-h-[70vh] flex-col overflow-hidden rounded-[8px] border-2 border-border bg-card shadow-[6px_6px_0_var(--color-accent)] md:bottom-[102px] md:left-auto md:right-8 md:h-[min(520px,calc(100dvh-192px))] md:max-h-none md:w-[380px]`}
        >
          <div className="flex shrink-0 items-center justify-between gap-3 border-b-2 border-border bg-nav px-3.5 py-2 text-nav-text md:px-4 md:py-2.5">
            <div className="flex min-w-0 items-center gap-2.5">
              <LaboboAvatar size={40} className="labobo-header-avatar shrink-0" />
              <div className="min-w-0 leading-tight">
                <h2 className="text-[14px] font-bold md:text-[15px]">Labobo</h2>
                <p className="flex items-center gap-1.5 text-[11px] font-medium opacity-80">
                  <span aria-hidden="true" className="h-2 w-2 rounded-full border border-border bg-success" />
                  En ligne
                </p>
              </div>
            </div>
            <div className="flex items-center gap-1">
              <button
                type="button"
                onClick={handleReset}
                aria-label="Nouvelle conversation"
                className="relative flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-transparent text-nav-text transition-colors before:absolute before:-inset-1.5 before:content-[''] hover:bg-black/10"
              >
                <RotateCcw size={15} strokeWidth={2.5} aria-hidden="true" />
              </button>
              <button
                type="button"
                onClick={closePanel}
                aria-label="Fermer l'assistant"
                className="relative flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-transparent text-nav-text transition-colors before:absolute before:-inset-1.5 before:content-[''] hover:bg-black/10"
              >
                <X size={16} strokeWidth={2.5} aria-hidden="true" />
              </button>
            </div>
          </div>

          <div
            ref={messagesRef}
            className="min-h-0 flex-1 overflow-y-auto px-3 py-2.5 md:px-4 md:py-3"
            aria-live="polite"
            aria-busy={streaming}
          >
            {showWelcome && <p className={ASSISTANT_BUBBLE_CLASS}>{ASSISTANT_WELCOME}</p>}
            {(messages.length > 0 || pending) && (
              <div className="mt-2.5 flex flex-col gap-1.5 md:mt-3 md:gap-2">
                {messages.map((message) => (
                  <p key={message.id} className={messageBubbleClass(message)}>
                    {message.text}
                  </p>
                ))}
                {pending && !streaming && (
                  <div
                    role="status"
                    className="flex max-w-[90%] items-center gap-1.5 self-start rounded-2xl rounded-bl-md border border-border/30 bg-selected p-2.5 md:p-3"
                  >
                    <span className="sr-only">L'assistant écrit…</span>
                    {TYPING_DOT_DELAYS.map((delayClass) => (
                      <span
                        key={delayClass}
                        aria-hidden="true"
                        className={`h-1.5 w-1.5 animate-bounce rounded-full bg-text/60 motion-reduce:animate-none ${delayClass}`}
                      />
                    ))}
                  </div>
                )}
              </div>
            )}
            {faqRendered && (
              <AssistantQuickReplies
                replies={ASSISTANT_REPLIES}
                onSelect={handleQuickReply}
                className={`mt-2.5 md:mt-3 ${faqVisible ? 'assistant-chip-in' : 'assistant-chip-out'}`}
                onAnimationEnd={handleChipAnimationEnd}
              />
            )}
          </div>

          {debriefAvailable && open && (
            <button
              type="button"
              onClick={handleDebriefRequest}
              disabled={pending}
              className="mx-3 mb-1 shrink-0 rounded-full border border-border bg-selected px-3 py-1.5 text-[12px] font-semibold text-text transition-colors hover:border-accent disabled:opacity-60"
            >
              J'ai un conseil pour toi 👀
            </button>
          )}

          <form onSubmit={handleSubmit} className="shrink-0 px-3 pb-1.5 pt-2">
            <div className="flex items-center gap-1 rounded-full border border-border/30 bg-selected py-1 pl-1.5 pr-1 transition-colors focus-within:border-accent">
              <button
                ref={faqButtonRef}
                type="button"
                onClick={toggleFaq}
                aria-label="Questions fréquentes"
                aria-expanded={faqVisible}
                disabled={pending}
                className={`relative flex h-8 w-8 shrink-0 items-center justify-center rounded-full transition-colors before:absolute before:-inset-1.5 before:content-[''] hover:bg-black/5 hover:text-accent disabled:cursor-not-allowed disabled:opacity-60 ${faqVisible ? 'text-accent' : 'text-muted'}`}
              >
                <CircleHelp size={18} strokeWidth={2} aria-hidden="true" />
              </button>
              <input
                type="text"
                value={draft}
                onChange={(event) => setDraft(event.target.value)}
                placeholder="Écris ta question…"
                aria-label="Écris ta question"
                maxLength={MAX_MESSAGE_LENGTH}
                disabled={pending}
                className="h-9 min-w-0 flex-1 border-0 bg-transparent px-1.5 text-[14px] text-text placeholder:text-muted focus:outline-none"
              />
              <button
                type="submit"
                aria-label="Envoyer la question"
                disabled={!canSend}
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-accent text-card transition-transform hover:scale-105 active:scale-95 disabled:opacity-40 disabled:hover:scale-100"
              >
                <Send size={16} strokeWidth={2} aria-hidden="true" />
              </button>
            </div>
          </form>
          <p
            className={`shrink-0 truncate pb-2 pl-[61px] pr-3 text-left text-[10.5px] ${draft.length >= MAX_MESSAGE_LENGTH ? 'text-accent' : 'text-muted'}`}
            aria-live="polite"
          >
            {draft.length >= LENGTH_WARNING_THRESHOLD
              ? `${draft.length}/${MAX_MESSAGE_LENGTH} caractères, fais court 😉`
              : 'Labobo peut se tromper, vérifie les infos importantes.'}
          </p>
        </div>
      )}
    </>,
    document.body
  );
};
