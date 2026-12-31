import { useState, useEffect } from 'react';
import { statsApi } from '../api/adminApi';
import type { AdminStats } from '../api/adminApi';
import { panel, tableHead, emptyState } from '../styles/ui';
import { SkeletonLines } from './common/Skeleton';
import { DeltaBadge } from './common/DeltaBadge';
import { takeDeltas, type Deltas } from '../utils/adminSeen';

const nf = new Intl.NumberFormat('fr-FR');

export const AdminSimulationsPanel = () => {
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
          takeDeltas('simulations', {
            total: data.totalSimulations,
            completed: data.completedSimulations,
            abandoned: data.abandonedSimulations,
            placement: data.placementSimulations,
            placementCompleted: data.placementCompleted,
            guestPlacement: data.guestPlacementSimulations,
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

  const share = (count: number) => stats.totalSimulations === 0
    ? '—'
    : `${((count / stats.totalSimulations) * 100).toFixed(1)} %`;

  const simulationRows = [
    {
      label: 'Terminées',
      value: nf.format(stats.completedSimulations),
      delta: deltas.completed,
      detail: `${share(stats.completedSimulations)} des simulations`
    },
    {
      label: 'En cours',
      value: nf.format(stats.inProgressSimulations),
      detail: `${share(stats.inProgressSimulations)} des simulations`
    },
    {
      label: 'Abandonnées',
      value: nf.format(stats.abandonedSimulations),
      delta: deltas.abandoned,
      detail: `${share(stats.abandonedSimulations)} des simulations`
    },
    {
      label: 'Taux de finalisation',
      value: stats.completionRate === null ? '—' : `${stats.completionRate} %`,
      detail: 'terminées / lancées'
    },
    {
      label: 'Mini-tests',
      value: nf.format(stats.placementSimulations),
      delta: deltas.placement,
      detail: `${share(stats.placementSimulations)} des simulations`
    },
    {
      label: 'Mini-tests terminés',
      value: nf.format(stats.placementCompleted),
      delta: deltas.placementCompleted,
      detail: `${share(stats.placementCompleted)} des simulations`
    },
    {
      label: 'Mini-tests visiteurs',
      value: nf.format(stats.guestPlacementSimulations),
      delta: deltas.guestPlacement,
      detail: `${share(stats.guestPlacementSimulations)} des simulations`
    },
    {
      label: 'Simulations / utilisateur actif',
      value: stats.averageSimulationsPerActiveUser === null
        ? '—'
        : stats.averageSimulationsPerActiveUser.toFixed(1),
      detail: 'comptes inscrits ayant lancé au moins une simulation'
    }
  ];

  return (
    <div className={panel}>
      <div className="px-6 py-4 border-b border-border-subtle">
        <h3 className="font-serif font-bold text-lg text-navy-900">Simulations</h3>
        <p className="text-xs text-ink-secondary">
          {nf.format(stats.totalSimulations)} simulations lancées au total
          <DeltaBadge value={deltas.total} className="ml-1.5" />
        </p>
      </div>
      <div className="overflow-x-auto">
        <table className="w-full text-sm text-left">
          <thead className={tableHead}>
            <tr>
              <th className="px-6 py-3 font-medium">Indicateur</th>
              <th className="px-6 py-3 font-medium text-right">Valeur</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border-subtle">
            {simulationRows.map(row => (
              <tr key={row.label} className="hover:bg-surface-elevated transition">
                <td className="px-6 py-4 font-medium text-ink">
                  {row.label}
                  <span className="ml-1 text-xs font-normal text-ink-secondary">({row.detail})</span>
                </td>
                <td className="px-6 py-4 text-right font-serif text-2xl font-bold text-navy-900">
                  <span className="inline-flex items-center justify-end gap-1.5">
                    <DeltaBadge value={'delta' in row ? row.delta : undefined} />
                    {row.value}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};
