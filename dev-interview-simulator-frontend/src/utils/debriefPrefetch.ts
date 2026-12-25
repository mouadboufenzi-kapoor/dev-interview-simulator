import { streamSimulationDebrief } from '../api/assistantApi';
import type { AssistantChatResponse } from '../types';
import type { LaboboDebriefSignal } from './laboboIntro';

export const LABOBO_DEBRIEF_READY_EVENT = 'labobo:debrief-ready';

const PREFETCH_TIMEOUT_MS = 25000;

type PrefetchState =
  | { status: 'loading' }
  | { status: 'ready'; response: AssistantChatResponse }
  | { status: 'failed' };

const prefetched = new Map<number, PrefetchState>();

const notify = (simulationId: number): void => {
  window.dispatchEvent(new CustomEvent<number>(LABOBO_DEBRIEF_READY_EVENT, { detail: simulationId }));
};

export const getPrefetchedDebrief = (simulationId: number): AssistantChatResponse | null => {
  const state = prefetched.get(simulationId);
  return state?.status === 'ready' ? state.response : null;
};

export const getPrefetchStatus = (simulationId: number): PrefetchState['status'] | null =>
  prefetched.get(simulationId)?.status ?? null;

export const consumePrefetchedDebrief = (simulationId: number): void => {
  prefetched.delete(simulationId);
};

export const prefetchDebrief = (signal: LaboboDebriefSignal): void => {
  if (prefetched.has(signal.simulationId)) return;
  prefetched.set(signal.simulationId, { status: 'loading' });
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), PREFETCH_TIMEOUT_MS);
  let failed = false;
  let response: AssistantChatResponse | null = null;

  streamSimulationDebrief(
    signal.simulationId,
    undefined,
    signal.guestAccessToken ?? undefined,
    signal.estimatedLevel,
    signal.nextPlacementLevel,
    {
      onStart: () => {},
      onDelta: () => {},
      onDone: (done) => {
        response = done;
      },
      onError: () => {
        failed = true;
      },
    },
    controller.signal
  )
    .then(() => {
      if (!failed && response && response.reply.trim().length > 0) {
        prefetched.set(signal.simulationId, { status: 'ready', response });
      } else {
        prefetched.set(signal.simulationId, { status: 'failed' });
      }
    })
    .catch((error: unknown) => {
      console.error('Préparation du verdict de Labobo impossible', error);
      prefetched.set(signal.simulationId, { status: 'failed' });
    })
    .finally(() => {
      window.clearTimeout(timer);
      notify(signal.simulationId);
    });
};
