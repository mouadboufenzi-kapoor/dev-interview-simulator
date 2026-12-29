import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { ArrowRight, RotateCcw, Send, X } from 'lucide-react';
import {
  ASSISTANT_REPLIES,
  ASSISTANT_THINKING_WORDS,
  ASSISTANT_WELCOMES,
  ASSISTANT_WELCOME_BACK,
  ASSISTANT_WELCOME_SIGNED_IN,
  ASSISTANT_ACTION_MISTAKES,
  ASSISTANT_ACTION_PREPARE,
  LABOBO_TEASER_MOBILE_TEXT,
  LABOBO_TEASER_TEXT,
  type AssistantReply,
} from '../content/landing';
import { useAssistantChat, type AssistantMessage } from '../hooks/useAssistantChat';
import type { AssistantChatResponse } from '../types';
import { AssistantQuickReplies } from './AssistantQuickReplies';
import { LaboboAvatar } from './LaboboAvatar';
import {
  LABOBO_CONTINUE_PLACEMENT_EVENT,
  LABOBO_DEBRIEF_EVENT,
  LABOBO_OPEN_EVENT,
  LABOBO_SIGNUP_EVENT,
  LABOBO_START_PLACEMENT_EVENT,
  type LaboboStartPlacementDetail,
  LABOBO_START_SIMULATION_EVENT,
  toStartSimulationRequest,
  getLaboboDebriefSignal,
  hasAnyLaboboDebrief,
  hasLaboboDebriefed,
  markLaboboDebriefed,
  unmarkLaboboDebriefed,
  type LaboboContinuePlacementDetail,
  type LaboboDebriefSignal,
  type LaboboStartSimulationDetail,
} from '../utils/laboboIntro';
import { useLaboboGaze } from '../hooks/useLaboboGaze';
import {
  LABOBO_DEBRIEF_READY_EVENT,
  consumePrefetchedDebrief,
  getPrefetchStatus,
  getPrefetchedDebrief,
  prefetchDebrief,
} from '../utils/debriefPrefetch';
import { trackEvent } from '../api/events';
import { fetchAssistantQuota, type AssistantQuota } from '../api/assistantApi';
import { readAuthToken } from '../api/client';

type FaqState = 'hidden' | 'visible' | 'leaving';

const CHIP_LEAVE_FALLBACK_MS = 200;
const PANEL_LEAVE_FALLBACK_MS = 260;
const MAX_MESSAGE_LENGTH = 300;
const LENGTH_WARNING_THRESHOLD = 240;

const THINKING_SLOW_DELAY_MS = 6000;
const GUEST_SLEEP_MESSAGE =
  'Labobo se repose jusqu’à demain : il a donné tous ses verdicts et réponses du jour. Crée ton compte gratuit pour continuer à recevoir ses avis.';
const USER_SLEEP_MESSAGE =
  'Labobo se repose : il a donné tous ses verdicts et réponses du jour. Reviens demain, il sera en forme.';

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

const TEASER_SEEN_KEY = 'labobo_teaser_seen';
const TEASER_DELAY_MS = 700;
const TEASER_VISIBLE_MS = 12000;
const ACTION_CHIP_CLASS =
  'inline-flex h-7 items-center whitespace-nowrap rounded-full border border-border/25 bg-card px-2.5 text-[11.5px] font-medium text-text transition-colors hover:border-accent hover:text-accent disabled:opacity-60';
const PROFILE_REPLY = ASSISTANT_REPLIES.find((reply) => reply.id === 'profil');

const readTeaserSeen = (): boolean => {
  try {
    return localStorage.getItem(TEASER_SEEN_KEY) === '1';
  } catch {
    return true;
  }
};

const markTeaserSeen = () => {
  try {
    localStorage.setItem(TEASER_SEEN_KEY, '1');
  } catch {
    return;
  }
};

type AssistantWidgetProps = {
  teaserAllowed?: boolean;
};

const WELCOME_INDEX_KEY = 'labobo_welcome_index';

const nextVisitorWelcome = (): string => {
  let index = 0;
  try {
    index = (Number(localStorage.getItem(WELCOME_INDEX_KEY)) + 1) % ASSISTANT_WELCOMES.length;
    if (!Number.isFinite(index)) index = 0;
    localStorage.setItem(WELCOME_INDEX_KEY, String(index));
  } catch {
    index = Math.floor(Math.random() * ASSISTANT_WELCOMES.length);
  }
  return ASSISTANT_WELCOMES[index];
};

export const AssistantWidget = ({ teaserAllowed = false }: AssistantWidgetProps) => {
  const [open, setOpen] = useState(false);
  const [visitorWelcome] = useState(nextVisitorWelcome);
  const [teaserMobile, setTeaserMobile] = useState(false);
  const [teaserVisible, setTeaserVisible] = useState(false);
  const [debriefSignal, setDebriefSignal] = useState<LaboboDebriefSignal | null>(() =>
    getLaboboDebriefSignal()
  );
  const [closing, setClosing] = useState(false);
  const [debriefStarting, setDebriefStarting] = useState(false);
  const [debriefPlaying, setDebriefPlaying] = useState(false);
  const [debriefAwaiting, setDebriefAwaiting] = useState(false);
  const [nextStepStarting, setNextStepStarting] = useState(false);
  const awaitingSignalRef = useRef<LaboboDebriefSignal | null>(null);
  const [quota, setQuota] = useState<AssistantQuota | null>(null);
  const [, setPrefetchVersion] = useState(0);
  const debriefInFlightRef = useRef<number | null>(null);
  const closingTimerRef = useRef<number | null>(null);
  const [faqState, setFaqState] = useState<FaqState>('hidden');
  const [dismissedFallbackId, setDismissedFallbackId] = useState<string | null>(null);
  const [dismissedDebriefId, setDismissedDebriefId] = useState<number | null>(null);
  const [thinkingWordIndex, setThinkingWordIndex] = useState(0);
  const [draft, setDraft] = useState('');
  const {
    messages,
    pending,
    streamingMessageId,
    send,
    startDebrief,
    playDebrief,
    answerLocally,
    reset,
    archivedMessages,
  } = useAssistantChat();
  const [archiveOpen, setArchiveOpen] = useState(false);
  const streaming = streamingMessageId !== null;
  const thinking = pending && !streaming && !debriefPlaying;
  const asleep = quota !== null && !quota.debriefAvailable && !quota.chatAvailable;
  const bubbleRef = useRef<HTMLButtonElement | null>(null);
  const wasOpenRef = useRef(false);
  const dropStaleDebriefRef = useRef<() => void>(() => {});
  const gaze = useLaboboGaze(bubbleRef, !open);

  useEffect(() => {
    const openFromOutside = () => {
      if (closingTimerRef.current !== null) window.clearTimeout(closingTimerRef.current);
      closingTimerRef.current = null;
      setClosing(false);
      setNextStepStarting(false);
      dropStaleDebriefRef.current();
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
    const syncTimer = window.setTimeout(() => setDebriefSignal(getLaboboDebriefSignal()), 0);
    return () => {
      window.clearTimeout(syncTimer);
      window.removeEventListener(LABOBO_DEBRIEF_EVENT, onDebrief);
    };
  }, []);

  useEffect(() => {
    if (pending) return;
    let cancelled = false;
    fetchAssistantQuota()
      .then((next) => {
        if (!cancelled) setQuota(next);
      })
      .catch((error: unknown) => {
        console.error('Lecture du quota de Labobo impossible', error);
      });
    return () => {
      cancelled = true;
    };
  }, [pending, open, debriefSignal]);

  useEffect(() => {
    if (!debriefSignal || !debriefSignal.vibrate || asleep) return;
    if (hasLaboboDebriefed(debriefSignal.simulationId)) return;
    prefetchDebrief(debriefSignal);
  }, [debriefSignal, asleep]);

  useEffect(() => {
    if (open && !wasOpenRef.current) trackEvent('assistant_opened');
    wasOpenRef.current = open;
  }, [open]);
  const panelRef = useRef<HTMLDivElement | null>(null);
  const messagesRef = useRef<HTMLDivElement | null>(null);
  const faqLeaveTimerRef = useRef<number | null>(null);
  const lastAssistantMessage = [...messages].reverse().find((message) => message.from === 'assistant');
  const lastAssistantId = lastAssistantMessage?.id ?? null;
  const lastVerdict = [...messages].reverse().find(
    (message) => message.from === 'assistant' && message.kind === 'debrief'
  );
  const isFallback = lastAssistantMessage?.kind === 'fallback';
  const autoOpenFaq = isFallback && lastAssistantId !== dismissedFallbackId;
  const faqVisible = !pending && (faqState === 'visible' || autoOpenFaq);
  const faqRendered = faqVisible || faqState === 'leaving';
  const canSend = !pending && !asleep && !debriefAwaiting && draft.trim().length > 0;
  const debriefAvailable =
    debriefSignal !== null && !hasLaboboDebriefed(debriefSignal.simulationId);
  const prefetchStatus =
    debriefAvailable && debriefSignal !== null ? getPrefetchStatus(debriefSignal.simulationId) : null;
  const bubbleAllowed =
    debriefSignal?.vibrate === true &&
    !open &&
    !asleep &&
    debriefSignal !== null &&
    dismissedDebriefId !== debriefSignal.simulationId;
  const showDebriefBubble = bubbleAllowed && prefetchStatus === 'ready';
  const showWritingBubble = bubbleAllowed && prefetchStatus === 'loading';
  const teaserBlocked = !teaserAllowed || open || asleep || debriefSignal !== null;
  const showTeaser = teaserVisible && !teaserBlocked;
  const signedIn = readAuthToken() !== null;

  useEffect(() => {
    if (teaserBlocked || readTeaserSeen()) return;
    const timer = window.setTimeout(() => {
      markTeaserSeen();
      setTeaserMobile(!window.matchMedia('(min-width: 768px)').matches);
      setTeaserVisible(true);
    }, TEASER_DELAY_MS);
    return () => window.clearTimeout(timer);
  }, [teaserBlocked]);

  useEffect(() => {
    if (!teaserVisible) return;
    const timer = window.setTimeout(() => setTeaserVisible(false), TEASER_VISIBLE_MS);
    return () => window.clearTimeout(timer);
  }, [teaserVisible]);

  const showWelcome =
    !asleep &&
    messages[0]?.kind !== 'debrief' &&
    !((debriefStarting || debriefPlaying || debriefAwaiting) && messages.length === 0);

  useEffect(() => {
    if (open) panelRef.current?.focus({ preventScroll: true });
  }, [open]);

  useEffect(() => {
    if (!thinking) return;
    const timer = window.setTimeout(() => {
      setThinkingWordIndex(ASSISTANT_THINKING_WORDS.length - 1);
    }, THINKING_SLOW_DELAY_MS);
    return () => {
      window.clearTimeout(timer);
      setThinkingWordIndex(0);
    };
  }, [thinking]);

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
    setNextStepStarting(false);
    dropStaleDebrief();
    setOpen(true);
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

  const handleTeaser = () => {
    setTeaserVisible(false);
    if (teaserMobile) {
      trackEvent('labobo_next_step_clicked', { metadata: { kind: 'TEASER_MOBILE' } });
      openPanel();
      return;
    }
    trackEvent('labobo_next_step_clicked', { metadata: { kind: 'TEASER' } });
    window.dispatchEvent(new Event(LABOBO_START_PLACEMENT_EVENT));
  };

  const handleActionPlacement = () => {
    trackEvent('assistant_quick_reply_clicked', { metadata: { replyId: 'action-placement' } });
    window.dispatchEvent(new Event(LABOBO_START_PLACEMENT_EVENT));
    closePanel();
  };

  const handleActionMessage = (replyId: string, text: string) => {
    trackEvent('assistant_quick_reply_clicked', { metadata: { replyId } });
    void send(text);
  };

  const handleSignup = () => {
    trackEvent('debrief_signup_clicked');
    window.dispatchEvent(new Event(LABOBO_SIGNUP_EVENT));
  };

  const showsSuggestion = (message: AssistantMessage): boolean =>
    message.from === 'assistant' &&
    message.kind === undefined &&
    message.id === lastAssistantId &&
    ((message.nextStep?.kind === 'SUGGESTED' && message.nextStep.simulation !== null) ||
      message.nextStep?.kind === 'PLACEMENT');

  const showsNextStep = (message: AssistantMessage): boolean =>
    showsSuggestion(message) ||
    (message.from === 'assistant' &&
    message.kind === 'debrief' &&
    message.id === lastVerdict?.id &&
    message.action !== 'SIGNUP' &&
    message.nextStep !== undefined &&
    message.simulationId !== undefined &&
    debriefSignal !== null &&
    message.simulationId === debriefSignal.simulationId);

  const handleNextStep = (message: AssistantMessage) => {
    const nextStep = message.nextStep;
    const simulationId = message.simulationId;
    if (!nextStep || nextStepStarting) return;
    if (nextStep.kind === 'PLACEMENT') {
      setNextStepStarting(true);
      trackEvent('labobo_next_step_clicked', { metadata: { kind: nextStep.kind } });
      window.dispatchEvent(
        new CustomEvent<LaboboStartPlacementDetail>(LABOBO_START_PLACEMENT_EVENT, {
          detail: { profileId: nextStep.simulation?.profileId ?? undefined },
        })
      );
      closePanel();
      return;
    }
    if (nextStep.kind === 'SUGGESTED') {
      const suggested = nextStep.simulation;
      if (!suggested) return;
      setNextStepStarting(true);
      trackEvent('labobo_next_step_clicked', { metadata: { kind: nextStep.kind } });
      window.dispatchEvent(
        new CustomEvent<LaboboStartSimulationDetail>(LABOBO_START_SIMULATION_EVENT, {
          detail: { simulation: toStartSimulationRequest(suggested) },
        })
      );
      closePanel();
      return;
    }
    if (simulationId === undefined) return;
    if (nextStep.kind === 'PLACEMENT_CONTINUE') {
      setNextStepStarting(true);
      trackEvent('labobo_next_step_clicked', { simulationId, metadata: { kind: nextStep.kind } });
      window.dispatchEvent(
        new CustomEvent<LaboboContinuePlacementDetail>(LABOBO_CONTINUE_PLACEMENT_EVENT, {
          detail: { simulationId },
        })
      );
      closePanel();
      return;
    }
    const simulation = nextStep.simulation;
    if (!simulation) return;
    setNextStepStarting(true);
    trackEvent('labobo_next_step_clicked', { simulationId, metadata: { kind: nextStep.kind } });
    window.dispatchEvent(
      new CustomEvent<LaboboStartSimulationDetail>(LABOBO_START_SIMULATION_EVENT, {
        detail: { simulationId, simulation: toStartSimulationRequest(simulation) },
      })
    );
    closePanel();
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
    awaitingSignalRef.current = null;
    setDebriefAwaiting(false);
    clearFaqLeaveTimer();
    setFaqState('hidden');
    setDismissedFallbackId(null);
    reset();
  };

  const dismissDebriefBubble = () => {
    if (debriefSignal) setDismissedDebriefId(debriefSignal.simulationId);
  };

  const startFreshConversation = () => {
    setArchiveOpen(false);
    clearFaqLeaveTimer();
    setFaqState('hidden');
    setDismissedFallbackId(null);
    reset();
  };

  const dropStaleDebrief = () => {
    if (pending || debriefInFlightRef.current !== null) return;
    const stale = messages.some(
      (message) =>
        message.kind === 'debrief' &&
        (debriefSignal === null ||
          (message.simulationId !== undefined && message.simulationId !== debriefSignal.simulationId))
    );
    if (stale) startFreshConversation();
  };

  useEffect(() => {
    dropStaleDebriefRef.current = dropStaleDebrief;
  });

  const handleDebriefRequest = () => {
    const signal = debriefSignal;
    if (!signal || !debriefAvailable || pending) return;
    markLaboboDebriefed(signal.simulationId);
    startFreshConversation();
    trackEvent('debrief_requested', { simulationId: signal.simulationId });
    finishClosing();
    setOpen(true);
    const ready = getPrefetchedDebrief(signal.simulationId);
    if (ready) {
      playPrefetched(signal.simulationId, ready);
      return;
    }
    if (getPrefetchStatus(signal.simulationId) === 'loading') {
      awaitingSignalRef.current = signal;
      setDebriefAwaiting(true);
      return;
    }
    requestDebrief(signal);
  };

  const playPrefetched = (simulationId: number, ready: AssistantChatResponse) => {
    consumePrefetchedDebrief(simulationId);
    setDebriefPlaying(true);
    void playDebrief(simulationId, ready).finally(() => setDebriefPlaying(false));
  };

  const requestDebrief = (signal: LaboboDebriefSignal) => {
    debriefInFlightRef.current = signal.simulationId;
    setDebriefStarting(true);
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

  useEffect(() => {
    const onReady = (event: Event) => {
      setPrefetchVersion((version) => version + 1);
      const simulationId = (event as CustomEvent<number>).detail;
      const awaited = awaitingSignalRef.current;
      if (!awaited || awaited.simulationId !== simulationId) return;
      awaitingSignalRef.current = null;
      setDebriefAwaiting(false);
      const ready = getPrefetchedDebrief(simulationId);
      if (ready) {
        playPrefetched(simulationId, ready);
      } else {
        requestDebrief(awaited);
      }
    };
    window.addEventListener(LABOBO_DEBRIEF_READY_EVENT, onReady);
    return () => window.removeEventListener(LABOBO_DEBRIEF_READY_EVENT, onReady);
  });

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
      {showWritingBubble && (
        <div className="labobo-verdict-bubble fixed bottom-[136px] right-3 z-40 w-[min(240px,calc(100vw-24px))] md:bottom-[148px] md:right-8 md:w-[270px]">
          <div className="relative rounded-[10px] border-2 border-border bg-accent shadow-[4px_4px_0_var(--color-brand)]">
            <button
              type="button"
              onClick={handleDebriefRequest}
              aria-label="Labobo rédige ton verdict, ouvrir le panneau"
              className="flex w-full items-center gap-2.5 rounded-[8px] bg-transparent py-2.5 pl-2.5 pr-3 text-left"
            >
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full border-2 border-border bg-card">
                <LaboboAvatar size={30} />
              </span>
              <span className="flex min-w-0 flex-col">
                <span className="text-[15px] font-bold leading-tight text-[#111111] md:text-[16px]">
                  Labobo rédige ton verdict
                </span>
                <span className="labobo-typing-dots mt-1 flex gap-1" aria-hidden="true">
                  <span />
                  <span />
                  <span />
                </span>
              </span>
            </button>
            <span
              aria-hidden="true"
              className="absolute -bottom-[7px] right-5 h-3 w-3 rotate-45 border-b-2 border-r-2 border-border bg-accent md:right-8"
            />
          </div>
        </div>
      )}

      {showTeaser && teaserMobile && (
        <div className="labobo-verdict-bubble fixed bottom-[136px] right-3 z-40 md:hidden">
          <button
            type="button"
            onClick={handleTeaser}
            aria-label="Ouvrir Labobo"
            className="relative rounded-[10px] border-2 border-border bg-card px-3 py-1.5 text-[13px] font-semibold text-text shadow-[3px_3px_0_var(--color-brand)]"
          >
            {LABOBO_TEASER_MOBILE_TEXT}
            <span
              aria-hidden="true"
              className="absolute -bottom-[7px] right-5 h-3 w-3 rotate-45 border-b-2 border-r-2 border-border bg-card"
            />
          </button>
        </div>
      )}

      {showTeaser && !teaserMobile && (
        <div className="labobo-verdict-bubble fixed bottom-[148px] right-8 z-40 hidden w-[240px] md:block">
          <div className="relative rounded-[10px] border-2 border-border bg-card shadow-[3px_3px_0_var(--color-brand)]">
            <button
              type="button"
              onClick={handleTeaser}
              aria-label="Relever le défi de Labobo : lancer le test de niveau"
              className="flex w-full flex-col items-start gap-1 rounded-[8px] bg-transparent py-2 pl-3 pr-8 text-left"
            >
              <span className="text-[13px] font-semibold leading-snug text-text">{LABOBO_TEASER_TEXT}</span>
              <span className="inline-flex items-center gap-1 text-[12px] font-bold text-accent-text">
                Relever le défi
                <ArrowRight size={13} strokeWidth={2.5} aria-hidden="true" />
              </span>
            </button>
            <button
              type="button"
              onClick={() => setTeaserVisible(false)}
              aria-label="Fermer la bulle de Labobo"
              className="absolute right-1 top-1 flex h-6 w-6 items-center justify-center rounded-full text-muted transition-colors hover:bg-selected hover:text-text"
            >
              <X size={12} strokeWidth={2.5} aria-hidden="true" />
            </button>
            <span
              aria-hidden="true"
              className="absolute -bottom-[7px] right-5 h-3 w-3 rotate-45 border-b-2 border-r-2 border-border bg-card md:right-8"
            />
          </div>
        </div>
      )}

      {showDebriefBubble && (
        <div className="labobo-verdict-bubble fixed bottom-[136px] right-3 z-40 w-[min(240px,calc(100vw-24px))] md:bottom-[148px] md:right-8 md:w-[270px]">
          <div className="relative rounded-[10px] border-2 border-border bg-accent shadow-[4px_4px_0_var(--color-brand)]">
            <button
              type="button"
              onClick={handleDebriefRequest}
              disabled={pending}
              aria-label="Ouvrir le verdict de Labobo sur ta simulation"
              className="flex w-full items-center gap-2.5 rounded-[8px] bg-transparent py-2.5 pl-2.5 pr-9 text-left transition-[filter] hover:brightness-105 disabled:opacity-60"
            >
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full border-2 border-border bg-card">
                <LaboboAvatar size={30} />
              </span>
              <span className="flex min-w-0 flex-col">
                <span className="text-[15px] font-bold leading-tight text-[#111111] md:text-[16px]">
                  Ton verdict est prêt
                </span>
                <span className="text-[12.5px] leading-snug text-[#111111]/75 md:text-[13px]">
                  Labobo a un avis franc pour toi
                </span>
              </span>
            </button>
            <button
              type="button"
              onClick={dismissDebriefBubble}
              aria-label="Fermer la bulle du verdict"
              className="absolute right-1.5 top-1.5 flex h-7 w-7 items-center justify-center rounded-full bg-transparent text-[#111111]/70 transition-colors hover:bg-black/10 hover:text-[#111111]"
            >
              <X size={14} strokeWidth={2.5} aria-hidden="true" />
            </button>
            <span
              aria-hidden="true"
              className="absolute -bottom-[7px] right-5 h-3 w-3 rotate-45 border-b-2 border-r-2 border-border bg-accent md:right-8"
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
          } else if (showDebriefBubble || showWritingBubble) {
            handleDebriefRequest();
          } else {
            openPanel();
          }
        }}
        aria-label={
          showDebriefBubble
            ? "Ouvrir Coach Labobo : ton verdict est prêt"
            : asleep
              ? 'Coach Labobo se repose jusqu’à demain'
              : "Ouvrir Coach Labobo, l'assistant InterviewLab"
        }
        aria-expanded={open}
        className={`assistant-bubble fixed bottom-[68px] -right-3 z-40 flex h-[64px] w-[64px] items-center justify-center motion-reduce:animate-none md:right-8 md:animate-none${showDebriefBubble ? ' labobo-debrief-vibrate' : ''}`}
      >
        {showDebriefBubble && <span aria-hidden="true" className="labobo-attention-halo" />}
        <LaboboAvatar size={64} gaze={gaze} asleep={asleep} className="labobo-launcher" />
        {asleep && (
          <span aria-hidden="true" className="labobo-zzz pointer-events-none absolute -top-3 left-1 text-[13px] font-bold text-muted">
            <span>z</span>
            <span>z</span>
            <span>z</span>
          </span>
        )}
        {showDebriefBubble && (
          <span
            aria-hidden="true"
            className="labobo-notif-badge absolute left-0 top-0 flex h-5 min-w-5 items-center justify-center rounded-full border-2 border-card bg-danger px-1 text-[11px] font-bold leading-none text-white"
          >
            1
          </span>
        )}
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
                hideFaq();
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
              <LaboboAvatar size={40} asleep={asleep} className="labobo-header-avatar shrink-0" />
              <div className="min-w-0 leading-tight">
                <h2 className="text-[14px] font-bold md:text-[15px]">Labobo</h2>
                <p className="flex items-center gap-1.5 text-[11px] font-medium opacity-80">
                  <span
                    aria-hidden="true"
                    className={`h-2 w-2 rounded-full border border-border ${asleep ? 'bg-muted' : 'bg-success'}`}
                  />
                  {asleep ? 'En veille' : 'En ligne'}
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
            {archivedMessages.length > 0 && !archiveOpen && (
              <button
                type="button"
                onClick={() => setArchiveOpen(true)}
                aria-label="Voir la conversation précédente"
                title="Voir la conversation précédente"
                className="mx-auto mb-2 flex h-5 items-center justify-center rounded-full border border-border/15 bg-selected px-2.5 text-[10px] font-bold leading-none tracking-[0.15em] text-muted shadow-sm transition-colors hover:border-accent/40 hover:text-text"
              >
                •••
              </button>
            )}
            {archivedMessages.length > 0 && archiveOpen && (
              <div className="mb-3 flex flex-col gap-2 opacity-75">
                {archivedMessages.map((message) => (
                  <div
                    key={`archived-${message.id}`}
                    className={message.from === 'user' ? 'flex justify-end' : 'flex flex-col items-start'}
                  >
                    <p className={messageBubbleClass(message)}>{message.text}</p>
                  </div>
                ))}
                <div className="flex items-center gap-2 py-1 text-[11px] text-muted" aria-hidden="true">
                  <span className="h-px flex-1 bg-border/20" />
                  Nouvelle conversation
                  <span className="h-px flex-1 bg-border/20" />
                </div>
              </div>
            )}
            {showWelcome && (
              <p className={ASSISTANT_BUBBLE_CLASS}>
                {hasAnyLaboboDebrief()
                  ? ASSISTANT_WELCOME_BACK
                  : signedIn
                    ? ASSISTANT_WELCOME_SIGNED_IN
                    : visitorWelcome}
              </p>
            )}
            {showWelcome && messages.length === 0 && !pending && (
              <div className="mt-2 flex flex-wrap gap-1.5">
                <button type="button" onClick={handleActionPlacement} className={ACTION_CHIP_CLASS}>
                  Tester mon niveau
                </button>
                <button
                  type="button"
                  onClick={() => handleActionMessage('action-prepare', ASSISTANT_ACTION_PREPARE)}
                  className={ACTION_CHIP_CLASS}
                >
                  Préparer mon entretien
                </button>
                {signedIn && (
                  <button
                    type="button"
                    onClick={() => handleActionMessage('action-mistakes', ASSISTANT_ACTION_MISTAKES)}
                    className={ACTION_CHIP_CLASS}
                  >
                    Comprendre mes erreurs
                  </button>
                )}
                {PROFILE_REPLY && (
                  <button
                    type="button"
                    onClick={() => handleQuickReply(PROFILE_REPLY)}
                    className={ACTION_CHIP_CLASS}
                  >
                    Quel profil choisir ?
                  </button>
                )}
              </div>
            )}
            {asleep && (
              <div className="flex flex-col items-start gap-1.5">
                <p className={ASSISTANT_BUBBLE_CLASS}>
                  {readAuthToken() ? USER_SLEEP_MESSAGE : GUEST_SLEEP_MESSAGE}
                </p>
                {!readAuthToken() && (
                  <button
                    type="button"
                    onClick={handleSignup}
                    className="rounded-full border border-border bg-cta-bg px-3 py-1.5 text-[12px] font-semibold text-cta-text transition-colors hover:border-accent"
                  >
                    Créer mon compte
                  </button>
                )}
              </div>
            )}
            {debriefAwaiting && (
              <div
                role="status"
                aria-label="Labobo rédige ton verdict"
                className="mt-2.5 flex max-w-[90%] items-center gap-2 self-start rounded-2xl rounded-bl-md border border-border/30 bg-selected p-2.5 md:mt-3 md:p-3"
              >
                <span className="text-[13px] font-semibold text-muted md:text-[14px]">Labobo rédige ton verdict</span>
                <span className="labobo-typing-dots flex gap-1" aria-hidden="true">
                  <span />
                  <span />
                  <span />
                </span>
              </div>
            )}
            {(messages.length > 0 || pending) && (
              <div className="mt-2.5 flex flex-col gap-1.5 md:mt-3 md:gap-2">
                {messages.map((message) => (
                  <div
                    key={message.id}
                    className={
                      message.from === 'user'
                        ? 'flex justify-end'
                        : 'flex flex-col items-start gap-1.5'
                    }
                  >
                    <p className={messageBubbleClass(message)}>{message.text}</p>
                    {message.from === 'assistant' && message.action === 'SIGNUP' && (
                      <button
                        type="button"
                        onClick={handleSignup}
                        className="rounded-full border border-border bg-cta-bg px-3 py-1.5 text-[12px] font-semibold text-cta-text transition-colors hover:border-accent"
                      >
                        Créer mon compte
                      </button>
                    )}
                    {showsNextStep(message) && message.nextStep && (
                      <button
                        type="button"
                        onClick={() => handleNextStep(message)}
                        disabled={nextStepStarting || pending}
                        className="inline-flex items-center gap-1 rounded-full border border-border bg-cta-bg px-3 py-1.5 text-[12px] font-semibold text-cta-text transition-colors hover:border-accent disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        <span>{message.nextStep.label}</span>
                        <ArrowRight size={14} strokeWidth={2.5} aria-hidden="true" />
                      </button>
                    )}
                    {message.kind === 'debrief' &&
                      message.id === lastAssistantId &&
                      message.action !== 'SIGNUP' &&
                      signedIn &&
                      !pending && (
                        <button
                          type="button"
                          onClick={() =>
                            handleActionMessage('action-mistakes-debrief', ASSISTANT_ACTION_MISTAKES)
                          }
                          className={ACTION_CHIP_CLASS}
                        >
                          Comprendre mes erreurs
                        </button>
                      )}
                  </div>
                ))}
                {thinking && (
                  <div
                    role="status"
                    aria-label="Labobo réfléchit"
                    className="flex max-w-[90%] items-center gap-2 self-start rounded-2xl rounded-bl-md border border-border/30 bg-selected p-2.5 md:p-3"
                  >
                    <span
                      aria-hidden="true"
                      className="labobo-thinking-text text-[13px] font-semibold md:text-[14px]"
                    >
                      {ASSISTANT_THINKING_WORDS[thinkingWordIndex]}
                    </span>
                    <span className="labobo-typing-dots flex gap-1 text-muted" aria-hidden="true">
                      <span />
                      <span />
                      <span />
                    </span>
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

          {debriefAvailable && open && !asleep && !debriefAwaiting && (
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
            <div className="flex items-center gap-1 rounded-full border border-border/30 bg-selected py-1 pl-3 pr-1 transition-colors focus-within:border-accent">
              <input
                type="text"
                value={draft}
                onChange={(event) => setDraft(event.target.value)}
                placeholder={asleep ? 'Labobo se repose…' : 'Écris ta question…'}
                aria-label="Écris ta question"
                maxLength={MAX_MESSAGE_LENGTH}
                disabled={pending || asleep || debriefAwaiting}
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
            className={`shrink-0 truncate px-3 pb-2 text-center text-[10.5px] ${draft.length >= MAX_MESSAGE_LENGTH ? 'text-accent' : 'text-muted'}`}
            aria-live="polite"
          >
            {draft.length >= LENGTH_WARNING_THRESHOLD
              ? `${draft.length}/${MAX_MESSAGE_LENGTH} caractères, fais court 😉`
              : asleep
                ? 'Labobo a beaucoup parlé aujourd\'hui, il revient demain 😴'
                : 'Labobo est une IA, il peut se tromper.'}
          </p>
        </div>
      )}
    </>,
    document.body
  );
};
