import { useCallback, useState } from 'react';
import { streamAssistantMessage } from '../api/assistantApi';
import { trackEvent } from '../api/events';

export type AssistantMessageFrom = 'user' | 'assistant';
export type AssistantMessageKind = 'error' | 'fallback';

export interface AssistantMessage {
  id: string;
  from: AssistantMessageFrom;
  text: string;
  kind?: AssistantMessageKind;
}

const CONVERSATION_ID_KEY = 'assistant_conversation_id';
const MESSAGES_KEY = 'assistant_messages';
const MAX_STORED_MESSAGES = 20;
const UNAVAILABLE_MESSAGE =
  'Je suis momentanément indisponible. En attendant, voici les questions fréquentes :';
const DEFAULT_ERROR_MESSAGE = 'Une erreur est survenue. Réessaie dans quelques instants.';
const INVALID_CONVERSATION_MARKER = 'identifiant de conversation';

let messageSequence = 0;

const createMessageId = (): string => {
  messageSequence += 1;
  return `${Date.now()}-${messageSequence}`;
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

const isStoredMessage = (value: unknown): value is AssistantMessage => {
  if (!value || typeof value !== 'object') return false;
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.id === 'string' &&
    (candidate.from === 'user' || candidate.from === 'assistant') &&
    typeof candidate.text === 'string' &&
    (candidate.kind === undefined ||
      candidate.kind === 'error' ||
      candidate.kind === 'fallback')
  );
};

const readStoredMessages = (): AssistantMessage[] => {
  try {
    const stored = sessionStorage.getItem(MESSAGES_KEY);
    if (!stored) return [];
    const parsed: unknown = JSON.parse(stored);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(isStoredMessage).slice(-MAX_STORED_MESSAGES);
  } catch (error) {
    console.error('Lecture des messages mémorisés impossible', error);
    return [];
  }
};

const writeStoredMessages = (messages: AssistantMessage[]): void => {
  try {
    sessionStorage.setItem(MESSAGES_KEY, JSON.stringify(messages.slice(-MAX_STORED_MESSAGES)));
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
  answerLocally: (question: string, answer: string) => void;
  reset: () => void;
}

export const useAssistantChat = (): AssistantChat => {
  const [messages, setMessages] = useState<AssistantMessage[]>(readStoredMessages);
  const [pending, setPending] = useState(false);
  const [conversationId, setConversationId] = useState<string | null>(readStoredConversationId);
  const [pendingRef] = useState(() => ({ current: false }));
  const [generationRef] = useState(() => ({ current: 0 }));
  const [abortRef] = useState(() => ({ current: null as AbortController | null }));
  const [streamingMessageId, setStreamingMessageId] = useState<string | null>(null);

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
    async (text: string, sentConversationId: string | undefined, generation: number) => {
      const controller = new AbortController();
      abortRef.current = controller;
      const streamingId = createMessageId();
      let bubbleShown = false;
      const isCurrent = () => generation === generationRef.current;
      const removeBubble = (current: AssistantMessage[]) =>
        current.filter((message) => message.id !== streamingId);
      try {
        await streamAssistantMessage(
          text,
          sentConversationId,
          {
            onStart: (startedConversationId) => {
              if (!isCurrent()) return;
              persistConversationId(startedConversationId);
              setConversationId(startedConversationId);
            },
            onDelta: (delta) => {
              if (!isCurrent()) return;
              if (!bubbleShown) {
                bubbleShown = true;
                setStreamingMessageId(streamingId);
                setMessages((current) => [
                  ...current,
                  { id: streamingId, from: 'assistant', text: delta },
                ]);
                return;
              }
              setMessages((current) =>
                current.map((message) =>
                  message.id === streamingId ? { ...message, text: message.text + delta } : message
                )
              );
            },
            onDone: (response) => {
              if (!isCurrent()) return;
              updateMessages((current) => [
                ...removeBubble(current),
                { id: streamingId, from: 'assistant', text: response.reply },
              ]);
            },
            onError: (status, message) => {
              if (!isCurrent()) return;
              updateMessages(removeBubble);
              reportError({ status, message });
            },
          },
          controller.signal
        );
      } catch (error) {
        if (isCurrent() && bubbleShown) updateMessages(removeBubble);
        throw error;
      } finally {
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
        await runStream(trimmed, sentConversationId ?? undefined, generation);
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
            await runStream(trimmed, undefined, generation);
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
    generationRef.current += 1;
    abortRef.current?.abort();
    abortRef.current = null;
    pendingRef.current = false;
    setPending(false);
    setStreamingMessageId(null);
    setConversationId(null);
    setMessages([]);
    clearStoredConversation();
  }, [abortRef, generationRef, pendingRef]);

  return { messages, pending, streamingMessageId, send, answerLocally, reset };
};
