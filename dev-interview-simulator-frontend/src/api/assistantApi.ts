import { apiBaseUrl, readAuthToken } from './client';
import { clearStoredAuth } from './authStorage';
import { readGuestId } from './guestDebriefIdentity';
import type { AssistantChatRequest, AssistantChatResponse, DifficultyLevel } from '../types';
import type { PlacementLevel } from '../utils/placementLevel';

const CHAT_STREAM_URL = `${apiBaseUrl}/assistant/chat/stream`;
const DEBRIEF_STREAM_URL = `${apiBaseUrl}/assistant/debrief`;
const STREAM_TIMEOUT_MS = 190000;
const EVENT_SEPARATOR = /\r?\n\r?\n/;
const LINE_SEPARATOR = /\r?\n/;
const EVENT_FIELD = 'event:';
const DATA_FIELD = 'data:';
const UNAUTHORIZED = 401;
const FORBIDDEN = 403;

export interface AssistantStreamHandlers {
  onStart: (conversationId: string) => void;
  onDelta: (text: string) => void;
  onDone: (response: AssistantChatResponse) => void;
  onError: (status: number, message: string) => void;
}

interface StreamEvent {
  name: string;
  data: string;
}

interface StreamFailurePayload {
  status: number;
  message: string;
}

export class AssistantStreamError extends Error {
  readonly response?: { status: number; data: unknown };

  constructor(message: string, response?: { status: number; data: unknown }) {
    super(message);
    this.name = 'AssistantStreamError';
    this.response = response;
  }
}

const buildHeaders = (guestAccessToken?: string): HeadersInit => {
  const token = readAuthToken();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream, application/json',
  };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (guestAccessToken) headers['X-Guest-Access-Token'] = guestAccessToken;
  headers['X-Guest-Id'] = readGuestId();
  return headers;
};

const readErrorBody = async (response: Response): Promise<unknown> => {
  try {
    return await response.json();
  } catch (error) {
    console.error('Réponse d’erreur de l’assistant illisible', error);
    return undefined;
  }
};

const parseEvent = (block: string): StreamEvent | null => {
  let name = 'message';
  const dataLines: string[] = [];
  for (const line of block.split(LINE_SEPARATOR)) {
    if (line.startsWith(EVENT_FIELD)) {
      name = line.slice(EVENT_FIELD.length).trim();
    } else if (line.startsWith(DATA_FIELD)) {
      dataLines.push(line.slice(DATA_FIELD.length).replace(/^ /, ''));
    }
  }
  return dataLines.length > 0 ? { name, data: dataLines.join('\n') } : null;
};

const dispatchEvent = (event: StreamEvent, handlers: AssistantStreamHandlers): boolean => {
  const payload: unknown = JSON.parse(event.data);
  switch (event.name) {
    case 'start':
      handlers.onStart((payload as { conversationId: string }).conversationId);
      return false;
    case 'delta':
      handlers.onDelta((payload as { text: string }).text);
      return false;
    case 'done':
      handlers.onDone(payload as AssistantChatResponse);
      return true;
    case 'error': {
      const failure = payload as StreamFailurePayload;
      handlers.onError(failure.status, failure.message);
      return true;
    }
    default:
      return false;
  }
};

const readEvents = async (
  body: ReadableStream<Uint8Array>,
  handlers: AssistantStreamHandlers
): Promise<boolean> => {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let finished = false;
  const dispatchBlock = (block: string) => {
    const event = parseEvent(block);
    if (event && dispatchEvent(event, handlers)) finished = true;
  };
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const blocks = buffer.split(EVENT_SEPARATOR);
    buffer = blocks.pop() ?? '';
    blocks.forEach(dispatchBlock);
  }
  buffer += decoder.decode();
  if (buffer.trim().length > 0) dispatchBlock(buffer);
  return finished;
};

const linkSignals = (external: AbortSignal): { signal: AbortSignal; release: () => void } => {
  const controller = new AbortController();
  const abort = () => controller.abort();
  const timer = window.setTimeout(abort, STREAM_TIMEOUT_MS);
  if (external.aborted) abort();
  external.addEventListener('abort', abort);
  return {
    signal: controller.signal,
    release: () => {
      window.clearTimeout(timer);
      external.removeEventListener('abort', abort);
    },
  };
};

const streamRequest = async (
  url: string,
  request: unknown,
  guestAccessToken: string | undefined,
  handlers: AssistantStreamHandlers,
  signal: AbortSignal
): Promise<void> => {
  const linked = linkSignals(signal);
  try {
    const response = await fetch(url, {
      method: 'POST',
      headers: buildHeaders(guestAccessToken),
      body: JSON.stringify(request),
      signal: linked.signal,
    });
    if (!response.ok) {
      if (response.status === UNAUTHORIZED || response.status === FORBIDDEN) clearStoredAuth();
      throw new AssistantStreamError('Requête refusée par l’assistant', {
        status: response.status,
        data: await readErrorBody(response),
      });
    }
    if (!response.body) {
      throw new AssistantStreamError('Flux de réponse absent');
    }
    const finished = await readEvents(response.body, handlers);
    if (!finished) {
      throw new AssistantStreamError('Flux de réponse interrompu');
    }
  } finally {
    linked.release();
  }
};

export const streamAssistantMessage = async (
  message: string,
  conversationId: string | undefined,
  handlers: AssistantStreamHandlers,
  signal: AbortSignal
): Promise<void> => {
  const request: AssistantChatRequest = conversationId ? { message, conversationId } : { message };
  await streamRequest(CHAT_STREAM_URL, request, undefined, handlers, signal);
};

export const streamSimulationDebrief = async (
  simulationId: number,
  conversationId: string | undefined,
  guestAccessToken: string | undefined,
  estimatedLevel: PlacementLevel | null,
  nextPlacementLevel: DifficultyLevel | null,
  handlers: AssistantStreamHandlers,
  signal: AbortSignal
): Promise<void> => {
  const request: Record<string, string | number> = { simulationId };
  if (conversationId) request.conversationId = conversationId;
  if (estimatedLevel) request.estimatedLevel = estimatedLevel;
  if (nextPlacementLevel) request.nextPlacementLevel = nextPlacementLevel;
  await streamRequest(DEBRIEF_STREAM_URL, request, guestAccessToken, handlers, signal);
};

export interface AssistantQuota {
  debriefAvailable: boolean;
  chatAvailable: boolean;
}

export const fetchAssistantQuota = async (): Promise<AssistantQuota> => {
  const response = await fetch(`${apiBaseUrl}/assistant/quota`, { headers: buildHeaders() });
  if (!response.ok) {
    throw new AssistantStreamError('Quota de l’assistant indisponible', {
      status: response.status,
      data: await readErrorBody(response),
    });
  }
  return (await response.json()) as AssistantQuota;
};
