import { useCallback, useEffect, useRef, useState } from 'react';
import {
  streamAssistantMessage,
  streamSimulationDebrief,
  type AssistantStreamHandlers,
} from '../api/assistantApi';
import { trackEvent } from '../api/events';
import type { AssistantChatResponse, DebriefNextStep, DifficultyLevel } from '../types';
import type { PlacementLevel } from '../utils/placementLevel';

export type AssistantMessageFrom = 'user' | 'assistant';
export type AssistantMessageKind = 'error' | 'fallback' | 'debrief';
export type AssistantMessageAction = 'SIGNUP';

export interface AssistantMessage {
  id: string;
  from: AssistantMessageFrom;
  text: string;
  kind?: AssistantMessageKind;
  action?: AssistantMessageAction;
  nextStep?: DebriefNextStep;
  simulationId?: number;
}

interface RevealAdvance {
  index: number;
  remaining: number;
}

const CONVERSATION_ID_KEY = 'assistant_conversation_id';
const MESSAGES_KEY = 'assistant_messages';
const ARCHIVED_MESSAGES_KEY = 'assistant_archived_messages';
const MAX_STORED_MESSAGES = 20;
const UNAVAILABLE_MESSAGE =
  'Je suis momentanément indisponible. En attendant, voici les questions fréquentes :';
const DEFAULT_ERROR_MESSAGE = 'Une erreur est survenue. Réessaie dans quelques instants.';
const INVALID_CONVERSATION_MARKER = 'identifiant de conversation';
const DEBRIEF_ERROR_MESSAGE = "Je n'ai pas pu récupérer ton débrief. Réessaie dans un instant.";
const REVEAL_CHARS_PER_SECOND = 60;
const REVEAL_MAX_PENDING_CHARS = 120;
const REVEAL_MAX_LAG_SECONDS = 2;

let messageSequence = 0;

const createMessageId = (): string => {
  messageSequence += 1;
  return `${Date.now()}-${messageSequence}`;
};

const isWhitespace = (character: string): boolean => /\s/.test(character);

const wordBoundary = (text: string, from: number, complete: boolean): number => {
  for (let index = from; index < text.length; index += 1) {
    if (isWhitespace(text[index])) return index + 1;
  }
  return complete ? text.length : -1;
};

const nextRevealIndex = (
  text: string,
  shown: number,
  budget: number,
  complete: boolean
): RevealAdvance => {
  let index = shown;
  let remaining = budget;
  while (index < text.length) {
    const boundary = wordBoundary(text, index, complete);
    if (boundary < 0) break;
    const length = boundary - index;
    if (length > remaining) break;
    index = boundary;
    remaining -= length;
  }
  return { index, remaining };
};

const readStoredConversationId = (): string | null => {
  try {
    const stored = sessionStorage.getItem(CONVERSATION_ID_KEY);
    return stored && stored.length > 0 ? stored : null;
  } catch (error) {
    console.error('Lecture de la conversation mémorisée impossible', error);
    return null;
  }
};

const isNextSimulation = (value: unknown): boolean => {
  if (value === null) return true;
  if (!value || typeof value !== 'object') return false;
  const candidate = value as Record<string, unknown>;
  return typeof candidate.mode === 'string';
};

const isDebriefNextStep = (value: unknown): boolean => {
  if (!value || typeof value !== 'object') return false;
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.kind === 'string' &&
    typeof candidate.label === 'string' &&
    (candidate.simulation === undefined ||
      candidate.simulation === null ||
      isNextSimulation(candidate.simulation))
  );
};

const isStoredMessage = (value: unknown): value is AssistantMessage => {
  if (!value || typeof value !== 'object') return false;
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.id === 'string' &&
    (candidate.from === 'user' || candidate.from === 'assistant') &&
    typeof candidate.text === 'string' &&
    (candidate.kind === undefined ||
      candidate.kind === 'error' ||
      candidate.kind === 'fallback' ||
      candidate.kind === 'debrief') &&
    (candidate.action === undefined || candidate.action === 'SIGNUP') &&
    (candidate.nextStep === undefined || isDebriefNextStep(candidate.nextStep)) &&
    (candidate.simulationId === undefined || typeof candidate.simulationId === 'number')
  );
};

const toStoredMessage = (message: AssistantMessage): AssistantMessage => {
  const stored: AssistantMessage = { id: message.id, from: message.from, text: message.text };
  if (message.kind) stored.kind = message.kind;
  if (message.action) stored.action = message.action;
  return stored;
};

const readStoredMessages = (key: string = MESSAGES_KEY): AssistantMessage[] => {
  try {
    const stored = sessionStorage.getItem(key);
    if (!stored) return [];
    const parsed: unknown = JSON.parse(stored);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(isStoredMessage).map(toStoredMessage).slice(-MAX_STORED_MESSAGES);
  } catch (error) {
    console.error('Lecture des messages mémorisés impossible', error);
    return [];
  }
};

const readArchivedMessages = (): AssistantMessage[] => readStoredMessages(ARCHIVED_MESSAGES_KEY);

const writeStoredMessages = (messages: AssistantMessage[], key: string = MESSAGES_KEY): void => {
  try {
    sessionStorage.setItem(
      key,
      JSON.stringify(messages.map(toStoredMessage).slice(-MAX_STORED_MESSAGES))
    );
  } catch (error) {
    console.error('Mémorisation des messages impossible', error);
  }
};

const clearStoredConversation = (): void => {
  try {
    sessionStorage.removeItem(CONVERSATION_ID_KEY);
    sessionStorage.removeItem(MESSAGES_KEY);
  } catch (error) {
    console.error('Effacement de la conversation mémorisée impossible', error);
  }
};

const persistConversationId = (conversationId: string | null): void => {
  try {
    if (conversationId) {
      sessionStorage.setItem(CONVERSATION_ID_KEY, conversationId);
    } else {
      sessionStorage.removeItem(CONVERSATION_ID_KEY);
    }
  } catch (error) {
    console.error('Mémorisation de l’identifiant de conversation impossible', error);
  }
};

interface AssistantErrorDetails {
  status?: number;
  message?: string;
}

const readErrorDetails = (error: unknown): AssistantErrorDetails => {
  const response = (
    error as { response?: { status?: number; data?: { message?: unknown } } }
  )?.response;
  const message = response?.data?.message;
  return {
    status: response?.status,
    message: typeof message === 'string' && message.trim().length > 0 ? message : undefined,
  };
};

const isInvalidConversationError = (message?: string): boolean =>
  message !== undefined && message.toLowerCase().includes(INVALID_CONVERSATION_MARKER);

export interface AssistantChat {
  messages: AssistantMessage[];
  pending: boolean;
  streamingMessageId: string | null;
  send: (text: string) => Promise<void>;
  startDebrief: (
    simulationId: number,
    guestAccessToken: string | null,
    estimatedLevel: PlacementLevel | null,
    nextPlacementLevel: DifficultyLevel | null
  ) => Promise<void>;
  playDebrief: (simulationId: number, response: AssistantChatResponse) => Promise<void>;
  answerLocally: (question: string, answer: string) => void;
  reset: () => void;
  archivedMessages: AssistantMessage[];
}

export const useAssistantChat = (): AssistantChat => {
  const [messages, setMessages] = useState<AssistantMessage[]>(() => readStoredMessages());
  const [archivedMessages, setArchivedMessages] = useState<AssistantMessage[]>(readArchivedMessages);
  const [pending, setPending] = useState(false);
  const [conversationId, setConversationId] = useState<string | null>(readStoredConversationId);
  const [pendingRef] = useState(() => ({ current: false }));
  const [generationRef] = useState(() => ({ current: 0 }));
  const [abortRef] = useState(() => ({ current: null as AbortController | null }));
  const revealCancelRef = useRef<(() => void) | null>(null);
  const [streamingMessageId, setStreamingMessageId] = useState<string | null>(null);

  useEffect(() => {
    return () => {
      revealCancelRef.current?.();
      abortRef.current?.abort();
    };
  }, [abortRef]);

  const updateMessages = useCallback(
    (updater: (current: AssistantMessage[]) => AssistantMessage[]) => {
      setMessages((current) => {
        const next = updater(current);
        writeStoredMessages(next);
        return next;
      });
    },
    []
  );

  const appendMessage = useCallback(
    (message: AssistantMessage) => {
      updateMessages((current) => [...current, message]);
    },
    [updateMessages]
  );

  const reportError = useCallback(
    (details: AssistantErrorDetails) => {
      if (details.status === undefined || details.status === 503) {
        appendMessage({
          id: createMessageId(),
          from: 'assistant',
          text: UNAVAILABLE_MESSAGE,
          kind: 'fallback',
        });
        return;
      }
      appendMessage({
        id: createMessageId(),
        from: 'assistant',
        text: details.message ?? DEFAULT_ERROR_MESSAGE,
        kind: 'error',
      });
    },
    [appendMessage]
  );

  const runStream = useCallback(
    async (
      stream: (handlers: AssistantStreamHandlers, signal: AbortSignal) => Promise<void>,
      generation: number,
      kind?: AssistantMessageKind,
      simulationId?: number
    ) => {
      const controller = new AbortController();
      abortRef.current = controller;
      const streamingId = createMessageId();
      const isCurrent = () => generation === generationRef.current;
      const removeBubble = (current: AssistantMessage[]) =>
        current.filter((message) => message.id !== streamingId);
      const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
      let bubbleShown = false;
      let published = '';
      let received = '';
      let shown = 0;
      let budget = 0;
      let lastFrame = 0;
      let frameId: number | null = null;
      let stopped = false;
      let finalResponse: AssistantChatResponse | null = null;
      let settleReveal: (() => void) | null = null;
      const revealFinished = new Promise<void>((resolve) => {
        settleReveal = resolve;
      });

      const stopFrames = () => {
        if (frameId !== null) {
          cancelAnimationFrame(frameId);
          frameId = null;
        }
        lastFrame = 0;
        budget = 0;
      };

      const resolveReveal = () => {
        if (settleReveal) {
          const settle = settleReveal;
          settleReveal = null;
          settle();
        }
      };

      const cancelReveal = () => {
        stopFrames();
        stopped = true;
        resolveReveal();
      };
      revealCancelRef.current = cancelReveal;

      const applyBubbleText = (text: string) => {
        if (!isCurrent() || text === published) return;
        published = text;
        if (!bubbleShown) {
          bubbleShown = true;
          setStreamingMessageId(streamingId);
          setMessages((current) => [
            ...current,
            { id: streamingId, from: 'assistant', text, ...(kind ? { kind } : {}) },
          ]);
          return;
        }
        setMessages((current) =>
          current.map((message) =>
            message.id === streamingId ? { ...message, text } : message
          )
        );
      };

      const finalize = (response: AssistantChatResponse) => {
        stopFrames();
        stopped = true;
        if (isCurrent()) {
          const action: AssistantMessageAction | undefined =
            response.action === 'SIGNUP' ? 'SIGNUP' : undefined;
          const nextStep = response.nextStep ?? undefined;
          updateMessages((current) => [
            ...removeBubble(current),
            {
              id: streamingId,
              from: 'assistant',
              text: response.reply,
              ...(kind ? { kind } : {}),
              ...(action ? { action } : {}),
              ...(nextStep ? { nextStep } : {}),
              ...(simulationId !== undefined ? { simulationId } : {}),
            },
          ]);
        }
        resolveReveal();
      };

      const step = (timestamp: number) => {
        frameId = null;
        if (stopped || !isCurrent()) return;
        if (lastFrame === 0) {
          lastFrame = timestamp;
          if (received.length > shown || finalResponse !== null) {
            frameId = requestAnimationFrame(step);
          }
          return;
        }
        const elapsed = Math.max(0, timestamp - lastFrame);
        lastFrame = timestamp;
        const pendingChars = received.length - shown;
        const speed =
          pendingChars > REVEAL_MAX_PENDING_CHARS
            ? Math.max(REVEAL_CHARS_PER_SECOND, pendingChars / REVEAL_MAX_LAG_SECONDS)
            : REVEAL_CHARS_PER_SECOND;
        budget += (elapsed / 1000) * speed;
        const complete = finalResponse !== null;
        const advance = nextRevealIndex(received, shown, budget, complete);
        shown = advance.index;
        budget = advance.remaining;
        applyBubbleText(received.slice(0, shown));
        if (complete && shown >= received.length) {
          finalize(finalResponse as AssistantChatResponse);
          return;
        }
        if (received.length > shown) {
          frameId = requestAnimationFrame(step);
        } else {
          lastFrame = 0;
          budget = 0;
        }
      };

      const scheduleFrame = () => {
        if (stopped || frameId !== null || !isCurrent()) return;
        frameId = requestAnimationFrame(step);
      };

      try {
        await stream(
          {
            onStart: (startedConversationId) => {
              if (!isCurrent()) return;
              persistConversationId(startedConversationId);
              setConversationId(startedConversationId);
            },
            onDelta: (delta) => {
              if (!isCurrent()) return;
              received += delta;
              if (reducedMotion) {
                applyBubbleText(received);
                return;
              }
              scheduleFrame();
            },
            onDone: (response) => {
              if (!isCurrent()) return;
              if (response.action === 'SIGNUP') {
                trackEvent(kind === 'debrief' ? 'debrief_guest_limit_reached' : 'chat_guest_limit_reached');
              }
              if (received.length === 0) {
                received = response.reply;
              } else if (response.reply !== received) {
                finalize(response);
                return;
              }
              finalResponse = response;
              if (reducedMotion || shown >= received.length) {
                finalize(response);
                return;
              }
              scheduleFrame();
            },
            onError: (status, message) => {
              if (!isCurrent()) {
                cancelReveal();
                return;
              }
              stopFrames();
              stopped = true;
              updateMessages(removeBubble);
              reportError({ status, message });
              resolveReveal();
            },
          },
          controller.signal
        );
        await revealFinished;
      } catch (error) {
        cancelReveal();
        if (isCurrent() && bubbleShown) updateMessages(removeBubble);
        throw error;
      } finally {
        cancelReveal();
        if (revealCancelRef.current === cancelReveal) revealCancelRef.current = null;
        if (abortRef.current === controller) abortRef.current = null;
        if (isCurrent()) setStreamingMessageId(null);
      }
    },
    [abortRef, generationRef, reportError, updateMessages]
  );

  const send = useCallback(
    async (text: string) => {
      const trimmed = text.trim();
      if (!trimmed || pendingRef.current) return;
      trackEvent('assistant_message_sent');
      pendingRef.current = true;
      setPending(true);
      const generation = generationRef.current;
      appendMessage({ id: createMessageId(), from: 'user', text: trimmed });
      const sentConversationId = conversationId;
      try {
        await runStream(
          (handlers, signal) =>
            streamAssistantMessage(trimmed, sentConversationId ?? undefined, handlers, signal),
          generation
        );
      } catch (error) {
        if (generation !== generationRef.current) return;
        const details = readErrorDetails(error);
        if (
          details.status === 400 &&
          sentConversationId &&
          isInvalidConversationError(details.message)
        ) {
          persistConversationId(null);
          setConversationId(null);
          try {
            await runStream(
              (handlers, signal) => streamAssistantMessage(trimmed, undefined, handlers, signal),
              generation
            );
          } catch (retryError) {
            if (generation !== generationRef.current) return;
            reportError(readErrorDetails(retryError));
          }
        } else {
          reportError(details);
        }
      } finally {
        if (generation === generationRef.current) {
          pendingRef.current = false;
          setPending(false);
        }
      }
    },
    [appendMessage, conversationId, generationRef, pendingRef, reportError, runStream]
  );

  const startDebrief = useCallback(
    async (
      simulationId: number,
      guestAccessToken: string | null,
      estimatedLevel: PlacementLevel | null,
      nextPlacementLevel: DifficultyLevel | null
    ) => {
      if (pendingRef.current) return;
      pendingRef.current = true;
      setPending(true);
      const generation = generationRef.current;
      try {
        await runStream(
          (handlers, signal) =>
            streamSimulationDebrief(
              simulationId,
              undefined,
              guestAccessToken ?? undefined,
              estimatedLevel,
              nextPlacementLevel,
              handlers,
              signal
            ),
          generation,
          'debrief',
          simulationId
        );
      } catch (error) {
        if (generation !== generationRef.current) return;
        const details = readErrorDetails(error);
        appendMessage({
          id: createMessageId(),
          from: 'assistant',
          text:
            details.status === 409 && details.message
              ? details.message
              : DEBRIEF_ERROR_MESSAGE,
          kind: 'error',
        });
      } finally {
        if (generation === generationRef.current) {
          pendingRef.current = false;
          setPending(false);
        }
      }
    },
    [appendMessage, generationRef, pendingRef, runStream]
  );

  const playDebrief = useCallback(
    async (simulationId: number, response: AssistantChatResponse) => {
      if (pendingRef.current) return;
      pendingRef.current = true;
      setPending(true);
      const generation = generationRef.current;
      try {
        await runStream(
          async (handlers) => {
            handlers.onStart(response.conversationId);
            handlers.onDelta(response.reply);
            handlers.onDone(response);
          },
          generation,
          'debrief',
          simulationId
        );
      } finally {
        if (generation === generationRef.current) {
          pendingRef.current = false;
          setPending(false);
        }
      }
    },
    [generationRef, pendingRef, runStream]
  );

  const answerLocally = useCallback(
    (question: string, answer: string) => {
      updateMessages((current) => [
        ...current,
        { id: createMessageId(), from: 'user', text: question },
        { id: createMessageId(), from: 'assistant', text: answer },
      ]);
    },
    [updateMessages]
  );

  const reset = useCallback(() => {
    const previous = readStoredMessages().filter((message) => message.kind !== 'error');
    if (previous.length > 0) {
      writeStoredMessages(previous, ARCHIVED_MESSAGES_KEY);
      setArchivedMessages(previous);
    }
    generationRef.current += 1;
    revealCancelRef.current?.();
    abortRef.current?.abort();
    abortRef.current = null;
    pendingRef.current = false;
    setPending(false);
    setStreamingMessageId(null);
    setConversationId(null);
    setMessages([]);
    clearStoredConversation();
  }, [abortRef, generationRef, pendingRef]);

  return {
    messages,
    pending,
    streamingMessageId,
    send,
    startDebrief,
    playDebrief,
    answerLocally,
    reset,
    archivedMessages,
  };
};
