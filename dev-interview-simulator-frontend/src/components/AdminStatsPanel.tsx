import { useState, useEffect } from 'react';
import { statsApi } from '../api/adminApi';
import type { AdminProfileStats, AdminStats } from '../api/adminApi';
import { panel, tableHead, emptyState } from '../styles/ui';
import { SkeletonLines } from './common/Skeleton';
import { DeltaBadge } from './common/DeltaBadge';
import { profileDeltaValues, takeDeltas, type Deltas } from '../utils/adminSeen';

const nf = new Intl.NumberFormat('fr-FR');

interface StatCardProps {
  label: string;
  value: number;
  hint: string;
  delta?: number;
  onClick?: () => void;
}

const StatCard = ({ label, value, hint, delta, onClick }: StatCardProps) => {
  const className =
    'bg-surface rounded-2xl border-[0.5px] border-card-border shadow-panel p-5 space-y-1 text-left w-full';
  const content = (
    <>
      <p className="text-xs uppercase tracking-wider text-ink-muted font-semibold">{label}</p>
      <p className="flex flex-wrap items-center gap-1.5 font-serif text-3xl font-bold text-navy-900">
        {nf.format(value)}
        <DeltaBadge value={delta} />
      </p>
      <p className="text-xs text-ink-secondary">{hint}</p>
    </>
  );

  if (!onClick) {
    return <div className={className}>{content}</div>;
  }

  return (
    <button
      type="button"
      onClick={onClick}
      className={`${className} cursor-pointer transition hover:bg-surface-elevated focus-visible:ring-2 focus-visible:ring-navy-900 focus-visible:ring-offset-2`}
    >
      {content}
    </button>
  );
};

interface Props {
  onOpenUsers: () => void;
  onOpenSimulations: () => void;
}

export const AdminStatsPanel = ({ onOpenUsers, onOpenSimulations }: Props) => {
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [error, setError] = useState(false);
  const [deltas, setDeltas] = useState<Deltas>({});

  useEffect(() => {
    let active = true;
    statsApi.getStats()
      .then((data) => {
        if (!active) return;
        setStats(data);
        setDeltas(
          takeDeltas('stats', {
            challenges: data.totalChallenges,
            users: data.totalUsers,
            simulations: data.totalSimulations,
            ...profileDeltaValues(data.byProfile),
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
        Impossible de charger les statistiques.
      </div>
    );
  }

  if (!stats) {
    return (
      <div className="bg-surface rounded-2xl border-[0.5px] border-card-border p-6">
        <SkeletonLines label="Chargement…" rows={4} />
      </div>
    );
  }

  const cards: StatCardProps[] = [
    {
      label: 'Contenus',
      value: stats.totalChallenges,
      delta: deltas.challenges,
      hint: `${stats.challengesDraft} brouillons · ${stats.challengesValidated} validés · ${stats.challengesArchived} archivés`
    },
    {
      label: 'Profils',
      value: stats.totalProfiles,
      hint: `${stats.activeProfiles} actifs`
    },
    {
      label: 'Utilisateurs',
      value: stats.totalUsers,
      delta: deltas.users,
      hint: `${stats.newUsersLast7Days} sur 7 j · ${stats.newUsersLast30Days} sur 30 j`,
      onClick: onOpenUsers
    },
    {
      label: 'Simulations',
      value: stats.totalSimulations,
      delta: deltas.simulations,
      hint: `${stats.completedSimulations} terminées · ${stats.inProgressSimulations} en cours`,
      onClick: onOpenSimulations
    }
  ];

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {cards.map(card => (
          <StatCard
            key={card.label}
            label={card.label}
            value={card.value}
            hint={card.hint}
            delta={card.delta}
            onClick={card.onClick}
          />
        ))}
      </div>

      <ProfileStatsTable rows={stats.byProfile} deltas={deltas} />
    </div>
  );
};

const Count = ({ value, delta }: { value: number; delta?: number }) => (
  <span className="inline-flex items-center justify-end gap-1.5">
    <DeltaBadge value={delta} />
    {nf.format(value)}
  </span>
);

export const ProfileStatsTable = ({ rows, deltas = {} }: { rows: AdminProfileStats[]; deltas?: Deltas }) => (
  <div className={panel}>
    <div className="px-6 py-4 border-b border-border-subtle">
      <h3 className="font-serif font-bold text-lg text-navy-900">Par profil</h3>
      <p className="text-xs text-ink-secondary">
        Un contenu rattaché à plusieurs profils est compté dans chacun.
      </p>
    </div>
    <div className="overflow-x-auto">
      <table className="w-full text-sm text-left">
        <thead className={tableHead}>
          <tr>
            <th className="px-6 py-3 font-medium">Profil</th>
            <th className="px-6 py-3 font-medium text-right">Contenus</th>
            <th className="px-6 py-3 font-medium text-right">Brouillons</th>
            <th className="px-6 py-3 font-medium text-right">Validés</th>
            <th className="px-6 py-3 font-medium text-right">Simulations</th>
            <th className="px-6 py-3 font-medium text-right">Terminées</th>
            <th className="px-6 py-3 font-medium text-right">Mini-tests</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border-subtle">
          {rows.map(row => (
            <tr key={row.profileId} className="hover:bg-surface-elevated transition">
              <td className="px-6 py-4 font-medium text-ink">{row.profileName}</td>
              <td className="px-6 py-4 text-right font-mono font-semibold text-navy-900">{nf.format(row.totalChallenges)}</td>
              <td className="px-6 py-4 text-right text-ink-secondary">{nf.format(row.challengesDraft)}</td>
              <td className="px-6 py-4 text-right text-ink-secondary">{nf.format(row.challengesValidated)}</td>
              <td className="px-6 py-4 text-right text-ink-secondary"><Count value={row.totalSimulations} delta={deltas[`${row.profileId}:totalSimulations`]} /></td>
              <td className="px-6 py-4 text-right text-ink-secondary"><Count value={row.completedSimulations} delta={deltas[`${row.profileId}:completedSimulations`]} /></td>
              <td className="px-6 py-4 text-right text-ink-secondary"><Count value={row.placementSimulations} delta={deltas[`${row.profileId}:placementSimulations`]} /></td>
            </tr>
          ))}
          {rows.length === 0 && (
            <tr>
              <td colSpan={7} className="px-6 py-4 text-ink-muted">Aucun profil à afficher.</td>
            </tr>
          )}
        </tbody>
      </table>
    </div>
  </div>
);
