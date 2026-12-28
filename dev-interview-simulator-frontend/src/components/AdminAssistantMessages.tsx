import { useEffect, useState } from 'react';
import {
  assistantStatsApi,
  type AssistantMessageKind,
  type AssistantMessageSample,
} from '../api/adminApi';
import { emptyState, panel } from '../styles/ui';
import { SkeletonLines } from './common/Skeleton';

const KINDS: { value: AssistantMessageKind; label: string }[] = [
  { value: 'all', label: 'Tout' },
  { value: 'debrief', label: 'Débriefs' },
  { value: 'chat', label: 'Messages libres' },
];

const formatTime = (value: string | null): string =>
  value === null
    ? ''
    : new Date(value).toLocaleString('fr-FR', {
        day: '2-digit',
        month: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
      });

interface Props {
  limit: number;
  pageSize?: number;
  title?: string;
}

export const AdminAssistantMessages = ({ limit, pageSize, title = 'Derniers échanges avec Labobo' }: Props) => {
  const [kind, setKind] = useState<AssistantMessageKind>('all');
  const [page, setPage] = useState(0);
  const [messages, setMessages] = useState<AssistantMessageSample[] | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    let active = true;
    assistantStatsApi
      .getMessages(kind, limit)
      .then((data) => {
        if (active) setMessages(data);
      })
      .catch(() => {
        if (active) setError(true);
      });
    return () => {
      active = false;
    };
  }, [kind, limit]);

  const selectKind = (value: AssistantMessageKind) => {
    if (value === kind) return;
    setKind(value);
    setPage(0);
    setMessages(null);
    setError(false);
  };

  return (
    <div className={panel}>
      <div className="px-4 py-3 border-b border-border-subtle space-y-2 sm:px-6">
        <div>
          <h3 className="font-serif font-bold text-lg text-navy-900">{title}</h3>
          <p className="text-xs text-ink-secondary">Anonymes, effacés automatiquement après 24 h.</p>
        </div>
        <div className="flex gap-1.5 overflow-x-auto">
          {KINDS.map((item) => (
            <button
              key={item.value}
              type="button"
              onClick={() => selectKind(item.value)}
              className={`shrink-0 px-3 py-1 rounded-full text-xs font-semibold transition ${
                kind === item.value
                  ? 'bg-navy-900 dark:bg-navy-800 text-white'
                  : 'bg-surface border border-border text-ink-secondary hover:bg-canvas-subtle'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>
      </div>

      {error ? (
        <p className={emptyState}>Impossible de charger les échanges.</p>
      ) : !messages ? (
        <div className="p-6">
          <SkeletonLines label="Chargement…" rows={3} />
        </div>
      ) : messages.length === 0 ? (
        <p className={emptyState}>Aucun échange sur les dernières 24 h.</p>
      ) : (
        <>
        <ul className="divide-y divide-border-subtle">
          {(pageSize ? messages.slice(page * pageSize, (page + 1) * pageSize) : messages).map((item, index) => (
            <li key={`${page}-${item.askedAt}-${index}`} className="px-4 py-3 space-y-1.5 sm:px-6">
              <div className="flex items-center gap-2 text-[11px] text-ink-muted">
                <span
                  className={`rounded-full border px-2 py-0.5 font-semibold ${
                    item.debrief
                      ? 'border-accent/30 bg-accent/10 text-accent-text'
                      : 'border-border-subtle bg-selected text-ink-secondary'
                  }`}
                >
                  {item.debrief ? 'Débrief' : 'Message'}
                </span>
                <span>{formatTime(item.askedAt)}</span>
              </div>
              {item.question && <p className="text-sm font-semibold text-ink">« {item.question} »</p>}
              {item.reply && (
                <p className="text-sm text-ink-secondary whitespace-pre-line">
                  <span className="font-semibold text-navy-900">Labobo : </span>
                  {item.reply}
                </p>
              )}
            </li>
          ))}
        </ul>
        {pageSize && messages.length > pageSize && (
          <div className="flex items-center justify-between gap-2 border-t border-border-subtle px-4 py-2.5 sm:px-6">
            <button
              type="button"
              onClick={() => setPage((current) => current - 1)}
              disabled={page === 0}
              className="rounded-full border border-border bg-surface px-3 py-1 text-xs font-semibold text-ink-secondary transition hover:bg-canvas-subtle disabled:opacity-40"
            >
              ← Précédent
            </button>
            <span className="text-xs text-ink-muted">
              Page {page + 1} / {Math.ceil(messages.length / pageSize)}
            </span>
            <button
              type="button"
              onClick={() => setPage((current) => current + 1)}
              disabled={(page + 1) * pageSize >= messages.length}
              className="rounded-full border border-border bg-surface px-3 py-1 text-xs font-semibold text-ink-secondary transition hover:bg-canvas-subtle disabled:opacity-40"
            >
              Suivant →
            </button>
          </div>
        )}
        </>
      )}
    </div>
  );
};
