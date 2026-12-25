import { useEffect, useState } from 'react';
import {
  assistantStatsApi,
  type AssistantStats,
  type AssistantStatsDays,
} from '../api/adminApi';
import { panel, tableHead, emptyState } from '../styles/ui';
import { SkeletonLines } from './common/Skeleton';

const nf = new Intl.NumberFormat('fr-FR');

const PERIODS: { value: AssistantStatsDays; label: string }[] = [
  { value: 1, label: "Aujourd'hui" },
  { value: 7, label: '7 jours' },
  { value: 30, label: '30 jours' },
];

const OUTCOME_LABELS: Record<string, string> = {
  ANSWERED: 'Réponses réussies',
  GUARD_CODE: 'Bloqué (code)',
  GUARD_LANGUAGE: 'Bloqué (langue)',
  RATE_LIMITED_IP: 'Limité (IP)',
  RATE_LIMITED_GLOBAL: 'Limité (global)',
  BUSY: 'Saturé',
  UNAVAILABLE: 'Indisponible',
  INVALID: 'Invalide',
  CANCELLED: 'Interrompu',
  DEBRIEF_ANSWERED: 'Débrief (IA)',
  DEBRIEF_FALLBACK: 'Débrief (secours)',
  DEBRIEF_CACHED: 'Débrief (cache)',
  DEBRIEF_TOO_FEW: 'Débrief (trop peu)',
  DEBRIEF_CANCELLED: 'Débrief interrompu',
  DEBRIEF_GUEST_LIMIT: 'Débrief (limite invité)',
  DEBRIEF_USER_LIMIT: 'Débrief (limite compte)',
  CHAT_GUEST_LIMIT: 'Chat (limite invité)',
  CHAT_USER_LIMIT: 'Chat (limite compte)',
};

const NO_CONVERSATION = 'Pas encore de conversation sur cette période.';

const formatPercent = (value: number | null): string =>
  value === null ? '—' : `${nf.format(value)} %`;

const formatLatency = (value: number | null): string =>
  value === null ? '—' : `${nf.format(Math.round(value))} ms`;

const formatDay = (date: string): string => {
  const parsed = new Date(`${date}T00:00:00`);
  return parsed.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit' });
};

interface StatCardProps {
  label: string;
  value: string;
  hint: string;
}

const StatCard = ({ label, value, hint }: StatCardProps) => (
  <div className="bg-surface rounded-2xl border-[0.5px] border-card-border shadow-panel p-5 space-y-1">
    <p className="text-xs uppercase tracking-wider text-ink-muted font-semibold">{label}</p>
    <p className="font-serif text-3xl font-bold text-navy-900">{value}</p>
    <p className="text-xs text-ink-secondary">{hint}</p>
  </div>
);

interface HealthRowProps {
  label: string;
  value: string;
  hint?: string;
}

const HealthRow = ({ label, value, hint }: HealthRowProps) => (
  <div className="rounded-xl border border-border-subtle bg-surface-elevated p-4 space-y-1">
    <p className="text-xs uppercase tracking-wider text-ink-muted font-semibold">{label}</p>
    <p className="font-serif text-2xl font-bold text-navy-900">{value}</p>
    {hint && <p className="text-xs text-ink-secondary">{hint}</p>}
  </div>
);

export const AdminAssistantPanel = () => {
  const [days, setDays] = useState<AssistantStatsDays>(7);
  const [stats, setStats] = useState<AssistantStats | null>(null);
  const [error, setError] = useState(false);

  const selectPeriod = (value: AssistantStatsDays) => {
    if (value === days) return;
    setDays(value);
    setStats(null);
    setError(false);
  };

  useEffect(() => {
    let active = true;
    assistantStatsApi
      .getStats(days)
      .then((data) => {
        if (active) setStats(data);
      })
      .catch(() => {
        if (active) setError(true);
      });
    return () => {
      active = false;
    };
  }, [days]);

  const cards: StatCardProps[] = stats
    ? [
        {
          label: 'Ouvertures',
          value: nf.format(stats.opens),
          hint: `${nf.format(stats.introTalkClicks)} clics depuis l'annonce`,
        },
        {
          label: 'Visiteurs ayant écrit',
          value: nf.format(stats.uniqueVisitors),
          hint: `${nf.format(stats.quickReplyClicks)} clics sur les questions rapides`,
        },
        {
          label: 'Conversations',
          value: nf.format(stats.conversations),
          hint: 'Nouvelles conversations ouvertes',
        },
        {
          label: 'Messages',
          value: nf.format(stats.messages),
          hint: `${formatPercent(stats.authenticatedShare)} par des utilisateurs connectés`,
        },
        {
          label: "Taux d'engagement",
          value: formatPercent(stats.openToMessageRate),
          hint: 'Ouverture → message envoyé',
        },
        {
          label: 'Messages par conversation',
          value:
            stats.messagesPerConversation === null
              ? '—'
              : nf.format(stats.messagesPerConversation),
          hint: 'Moyenne sur la période',
        },
      ]
    : [];

  const answered = stats?.outcomes.ANSWERED ?? 0;
  const unavailable = stats?.outcomes.UNAVAILABLE ?? 0;
  const rateLimitedIp = stats?.outcomes.RATE_LIMITED_IP ?? 0;
  const rateLimitedGlobal = stats?.outcomes.RATE_LIMITED_GLOBAL ?? 0;
  const rateLimited = rateLimitedIp + rateLimitedGlobal;
  const chatSteps = stats ? Object.entries(stats.chatSteps) : [];
  const totalStepAnswers = chatSteps.reduce((sum, [, count]) => sum + count, 0);
  const maxDaily = stats
    ? Math.max(
        1,
        ...stats.daily.flatMap((day) => [day.messages, day.conversations])
      )
    : 1;
  const dailyEmpty =
    !stats || stats.daily.every((day) => day.messages === 0 && day.conversations === 0 && day.opens === 0);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-sm font-semibold text-ink-secondary">Période :</span>
        {PERIODS.map((period) => (
          <button
            key={period.value}
            type="button"
            onClick={() => selectPeriod(period.value)}
            className={`px-3 py-1.5 rounded-xl text-sm font-semibold transition ${
              days === period.value
                ? 'bg-navy-900 dark:bg-navy-800 text-white'
                : 'bg-surface border border-border text-ink-secondary hover:bg-canvas-subtle'
            }`}
          >
            {period.label}
          </button>
        ))}
      </div>

      {error ? (
        <div className={`bg-surface rounded-2xl border-[0.5px] border-card-border ${emptyState}`}>
          Impossible de charger les statistiques de Labobo.
        </div>
      ) : !stats ? (
        <div className="bg-surface rounded-2xl border-[0.5px] border-card-border p-6">
          <SkeletonLines label="Chargement…" rows={4} />
        </div>
      ) : (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
            {cards.map((card) => (
              <StatCard
                key={card.label}
                label={card.label}
                value={card.value}
                hint={card.hint}
              />
            ))}
          </div>

          <div className={panel}>
            <div className="px-6 py-4 border-b border-border-subtle">
              <h3 className="font-serif font-bold text-lg text-navy-900">Santé</h3>
              <p className="text-xs text-ink-secondary">
                Réponses, limites et temps de réponse de l'assistant sur la période.
              </p>
            </div>
            <div className="p-6 space-y-5">
              {stats.messages === 0 ? (
                <p className={`${emptyState} rounded-xl border border-border-subtle`}>
                  {NO_CONVERSATION}
                </p>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
                  <HealthRow
                    label="Réponses réussies"
                    value={nf.format(answered)}
                    hint={`${formatPercent(stats.fallbackRate)} via un modèle de secours`}
                  />
                  <HealthRow
                    label="Indisponibilités"
                    value={nf.format(unavailable)}
                    hint="Toute la chaîne en échec"
                  />
                  <HealthRow
                    label="Limites atteintes"
                    value={nf.format(rateLimited)}
                    hint={`${nf.format(rateLimitedIp)} par IP · ${nf.format(rateLimitedGlobal)} globale`}
                  />
                  <HealthRow
                    label="Temps de réponse médian"
                    value={formatLatency(stats.latencyMedianMs)}
                    hint="Réponses réussies"
                  />
                  <HealthRow
                    label="Temps de réponse p95"
                    value={formatLatency(stats.latencyP95Ms)}
                    hint="95 % des réponses sous ce seuil"
                  />
                  <HealthRow
                    label="Taux de bascule"
                    value={formatPercent(stats.fallbackRate)}
                    hint="Réponses avec un modèle de secours"
                  />
                </div>
              )}

              <div>
                <h4 className="text-sm font-semibold text-navy-900 mb-2">
                  Répartition par modèle
                </h4>
                {chatSteps.length === 0 ? (
                  <p className="text-sm text-ink-muted">{NO_CONVERSATION}</p>
                ) : (
                  <div className="overflow-x-auto rounded-xl border border-border-subtle">
                    <table className="w-full text-sm text-left">
                      <thead className={tableHead}>
                        <tr>
                          <th className="px-4 py-2 font-medium">Étape</th>
                          <th className="px-4 py-2 font-medium text-right">Réponses</th>
                          <th className="px-4 py-2 font-medium text-right">Part</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-border-subtle">
                        {chatSteps.map(([step, count]) => (
                          <tr key={step} className="hover:bg-surface-elevated transition">
                            <td className="px-4 py-2 font-mono text-ink">{step}</td>
                            <td className="px-4 py-2 text-right font-semibold text-navy-900">
                              {nf.format(count)}
                            </td>
                            <td className="px-4 py-2 text-right text-ink-secondary">
                              {totalStepAnswers === 0
                                ? '—'
                                : `${nf.format(Math.round((count * 1000) / totalStepAnswers) / 10)} %`}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>

              <div>
                <h4 className="text-sm font-semibold text-navy-900 mb-2">
                  Détail des issues
                </h4>
                <div className="flex flex-wrap gap-2">
                  {Object.entries(stats.outcomes).map(([outcome, count]) => (
                    <span
                      key={outcome}
                      className="inline-flex items-center gap-1.5 rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-ink-secondary"
                    >
                      {OUTCOME_LABELS[outcome] ?? outcome}
                      <strong className="font-mono text-navy-900">{nf.format(count)}</strong>
                    </span>
                  ))}
                </div>
              </div>
            </div>
          </div>

          <div className={panel}>
            <div className="px-6 py-4 border-b border-border-subtle flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 className="font-serif font-bold text-lg text-navy-900">Par jour</h3>
                <p className="text-xs text-ink-secondary">
                  Messages et conversations sur la période.
                </p>
              </div>
              <div className="flex items-center gap-3 text-xs text-ink-secondary">
                <span className="inline-flex items-center gap-1.5">
                  <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-navy-900" />
                  Messages
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-ink-muted" />
                  Conversations
                </span>
              </div>
            </div>
            <div className="p-6">
              {dailyEmpty ? (
                <p className={emptyState}>{NO_CONVERSATION}</p>
              ) : (
                <div className="overflow-x-auto">
                  <div
                    className="flex items-end gap-2 min-w-[320px]"
                    style={{ minWidth: `${Math.max(320, stats.daily.length * 28)}px` }}
                  >
                    {stats.daily.map((day) => {
                      const messageHeight =
                        day.messages === 0 ? 0 : Math.max(3, Math.round((day.messages / maxDaily) * 100));
                      const conversationHeight =
                        day.conversations === 0
                          ? 0
                          : Math.max(3, Math.round((day.conversations / maxDaily) * 100));
                      return (
                        <div key={day.date} className="flex-1 flex flex-col items-center gap-1.5">
                          <div
                            className="flex h-36 w-full items-end justify-center gap-1"
                            title={`${formatDay(day.date)} : ${nf.format(day.messages)} messages, ${nf.format(day.conversations)} conversations, ${nf.format(day.opens)} ouvertures`}
                          >
                            <span
                              aria-hidden="true"
                              className="w-2.5 rounded-t bg-navy-900"
                              style={{ height: `${messageHeight}%` }}
                            />
                            <span
                              aria-hidden="true"
                              className="w-2.5 rounded-t bg-ink-muted"
                              style={{ height: `${conversationHeight}%` }}
                            />
                          </div>
                          <span className="text-[10px] text-ink-muted">{formatDay(day.date)}</span>
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  );
};
