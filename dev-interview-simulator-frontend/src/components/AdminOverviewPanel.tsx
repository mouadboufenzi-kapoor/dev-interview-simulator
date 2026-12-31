import { useEffect, useState } from 'react';
import {
  assistantStatsApi,
  statsApi,
  type AdminStats,
  type AssistantStats,
} from '../api/adminApi';
import { emptyState } from '../styles/ui';
import { SkeletonLines } from './common/Skeleton';
import { ProfileStatsTable } from './AdminStatsPanel';
import { AdminAssistantMessages } from './AdminAssistantMessages';
import { DeltaBadge } from './common/DeltaBadge';
import { profileDeltaValues, takeDeltas, type Deltas } from '../utils/adminSeen';

const nf = new Intl.NumberFormat('fr-FR');

const DEBRIEF_OUTCOMES = ['DEBRIEF_ANSWERED', 'DEBRIEF_FALLBACK', 'DEBRIEF_CACHED'];

interface TileProps {
  label: string;
  value: string;
  hint: string;
  delta?: number;
  hintDelta?: number;
  onClick?: () => void;
}

const Tile = ({ label, value, hint, delta, hintDelta, onClick }: TileProps) => {
  const className =
    'bg-surface rounded-2xl border-[0.5px] border-card-border shadow-panel p-4 space-y-0.5 text-left w-full sm:p-5';
  const content = (
    <>
      <p className="text-[11px] uppercase tracking-wider text-ink-muted font-semibold">{label}</p>
      <p className="flex flex-wrap items-center gap-1.5 font-serif text-2xl font-bold text-navy-900 sm:text-3xl">
        {value}
        <DeltaBadge value={delta} />
      </p>
      <p className="flex flex-wrap items-center gap-1 text-xs text-ink-secondary">
        {hint}
        <DeltaBadge value={hintDelta} />
      </p>
    </>
  );
  if (!onClick) return <div className={className}>{content}</div>;
  return (
    <button type="button" onClick={onClick} className={`${className} transition hover:bg-surface-elevated`}>
      {content}
    </button>
  );
};

interface Props {
  onOpenSimulations: () => void;
  onOpenUsers: () => void;
  onOpenAssistant: () => void;
}

export const AdminOverviewPanel = ({ onOpenSimulations, onOpenUsers, onOpenAssistant }: Props) => {
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [assistant, setAssistant] = useState<AssistantStats | null>(null);
  const [error, setError] = useState(false);
  const [deltas, setDeltas] = useState<Deltas>({});

  useEffect(() => {
    let active = true;
    Promise.all([statsApi.getStats(), assistantStatsApi.getStats(7)])
      .then(([general, labobo]) => {
        if (!active) return;
        setStats(general);
        setAssistant(labobo);
        setDeltas(
          takeDeltas('overview', {
            completed: general.completedSimulations,
            launched: general.totalSimulations,
            users: general.totalUsers,
            ...profileDeltaValues(general.byProfile),
          })
        );
      })
      .catch(() => {
        if (active) setError(true);
      });
    return () => {
      active = false;
    };
  }, []);

  if (error) {
    return (
      <div className={`bg-surface rounded-2xl border-[0.5px] border-card-border ${emptyState}`}>
        Impossible de charger l'aperçu.
      </div>
    );
  }

  if (!stats || !assistant) {
    return (
      <div className="bg-surface rounded-2xl border-[0.5px] border-card-border p-6">
        <SkeletonLines label="Chargement…" rows={4} />
      </div>
    );
  }

  const debriefs = DEBRIEF_OUTCOMES.reduce((sum, key) => sum + (assistant.outcomes[key] ?? 0), 0);
  const freeMessages = assistant.outcomes.ANSWERED ?? 0;

  return (
    <div className="space-y-5">
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3 sm:gap-4">
        <Tile
          label="Simulations terminées"
          value={nf.format(stats.completedSimulations)}
          hint={`sur ${nf.format(stats.totalSimulations)} lancées`}
          delta={deltas.completed}
          hintDelta={deltas.launched}
          onClick={onOpenSimulations}
        />
        <Tile
          label="Utilisateurs"
          value={nf.format(stats.totalUsers)}
          hint={`+${nf.format(stats.newUsersLast7Days)} sur 7 jours`}
          delta={deltas.users}
          onClick={onOpenUsers}
        />
        <Tile
          label="Labobo · 7 jours"
          value={nf.format(assistant.conversations)}
          hint={`conversations · ${nf.format(assistant.opens)} ouvertures`}
          onClick={onOpenAssistant}
        />
        <Tile
          label="Débriefs · messages"
          value={`${nf.format(debriefs)} · ${nf.format(freeMessages)}`}
          hint="débriefs · messages libres, 7 jours"
          onClick={onOpenAssistant}
        />
      </div>

      <ProfileStatsTable rows={stats.byProfile} deltas={deltas} />

      <AdminAssistantMessages limit={100} pageSize={10} />
    </div>
  );
};
