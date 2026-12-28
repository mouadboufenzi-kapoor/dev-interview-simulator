import { useState } from 'react';
import { Plus, RefreshCw } from 'lucide-react';
import { PageTitle } from './common/PageTitle';
import { AdminChallengeForm } from './AdminChallengeForm';
import { AdminProfilePanel } from './AdminProfilePanel';
import { AdminStatsPanel } from './AdminStatsPanel';
import { AdminSimulationsPanel } from './AdminSimulationsPanel';
import { AdminChallengesContent } from './AdminChallengesContent';
import { AdminGeneration } from './AdminGeneration';
import { AdminCoveragePanel } from './AdminCoveragePanel';
import { AdminUsersPanel } from './AdminUsersPanel';
import { AdminCategoriesPanel } from './AdminCategoriesPanel';
import { AdminAssistantPanel } from './AdminAssistantPanel';
import { AdminQualityPanel } from './AdminQualityPanel';
import { AdminOverviewPanel } from './AdminOverviewPanel';

type Space = 'overview' | 'activity' | 'content';

type Tab =
  | 'overview'
  | 'simulations'
  | 'users'
  | 'assistant'
  | 'stats'
  | 'content'
  | 'quality'
  | 'coverage'
  | 'generation'
  | 'categories'
  | 'profiles';

const SPACES: { id: Space; label: string; first: Tab }[] = [
  { id: 'overview', label: 'Aperçu', first: 'overview' },
  { id: 'activity', label: 'Activité', first: 'simulations' },
  { id: 'content', label: 'Contenu', first: 'content' },
];

const SUB_TABS: Record<Exclude<Space, 'overview'>, { id: Tab; label: string }[]> = {
  activity: [
    { id: 'simulations', label: 'Simulations' },
    { id: 'users', label: 'Utilisateurs' },
    { id: 'assistant', label: 'Labobo' },
    { id: 'stats', label: 'Statistiques' },
  ],
  content: [
    { id: 'content', label: 'Questions' },
    { id: 'quality', label: 'Qualité' },
    { id: 'coverage', label: 'Couverture' },
    { id: 'generation', label: 'Génération' },
    { id: 'categories', label: 'Catégories' },
    { id: 'profiles', label: 'Profils' },
  ],
};

const spaceOf = (tab: Tab): Space =>
  tab === 'overview'
    ? 'overview'
    : SUB_TABS.activity.some((item) => item.id === tab)
      ? 'activity'
      : 'content';

export const AdminDashboard = () => {
  const [editingId, setEditingId] = useState<number | null>(null);
  const [isCreating, setIsCreating] = useState(false);
  const [tab, setTab] = useState<Tab>('overview');
  const [refreshKey, setRefreshKey] = useState(0);

  if (isCreating || editingId) {
    return (
      <AdminChallengeForm
        challengeId={editingId || undefined}
        onBack={() => {
          setIsCreating(false);
          setEditingId(null);
        }}
        onSaved={() => {
          setIsCreating(false);
          setEditingId(null);
        }}
      />
    );
  }

  const space = spaceOf(tab);
  const subTabs = space === 'overview' ? [] : SUB_TABS[space];

  const renderTab = () => {
    switch (tab) {
      case 'overview':
        return (
          <AdminOverviewPanel
            onOpenSimulations={() => setTab('simulations')}
            onOpenUsers={() => setTab('users')}
            onOpenAssistant={() => setTab('assistant')}
          />
        );
      case 'simulations':
        return <AdminSimulationsPanel />;
      case 'users':
        return <AdminUsersPanel />;
      case 'assistant':
        return <AdminAssistantPanel />;
      case 'stats':
        return (
          <AdminStatsPanel
            onOpenUsers={() => setTab('users')}
            onOpenSimulations={() => setTab('simulations')}
          />
        );
      case 'quality':
        return <AdminQualityPanel onEdit={setEditingId} />;
      case 'coverage':
        return <AdminCoveragePanel />;
      case 'generation':
        return <AdminGeneration />;
      case 'categories':
        return <AdminCategoriesPanel />;
      case 'profiles':
        return <AdminProfilePanel />;
      default:
        return (
          <div className="space-y-3">
            <div className="flex justify-end">
              <button
                type="button"
                onClick={() => setIsCreating(true)}
                className="inline-flex items-center gap-1.5 rounded-full border border-border bg-surface px-3 py-1.5 text-xs font-semibold text-ink-secondary transition hover:bg-canvas-subtle"
              >
                <Plus className="w-3.5 h-3.5" />
                Nouvelle question
              </button>
            </div>
            <AdminChallengesContent onEdit={setEditingId} />
          </div>
        );
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between gap-3">
        <PageTitle>Administration</PageTitle>
        <button
          type="button"
          onClick={() => setRefreshKey((current) => current + 1)}
          className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-full border border-border bg-surface text-ink-secondary transition hover:bg-canvas-subtle hover:text-ink"
          aria-label="Rafraîchir les données"
          title="Rafraîchir les données"
        >
          <RefreshCw className="w-4 h-4" />
        </button>
      </div>

      <div className="space-y-3">
        <div className="grid grid-cols-3 gap-1 rounded-2xl border border-border bg-surface p-1">
          {SPACES.map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => setTab(item.first)}
              className={`rounded-xl py-2 text-sm font-semibold transition ${
                space === item.id
                  ? 'bg-navy-900 dark:bg-navy-800 text-white'
                  : 'text-ink-secondary hover:bg-canvas-subtle'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>

        {subTabs.length > 0 && (
          <div className="-mx-1 flex gap-1.5 overflow-x-auto px-1 pb-1">
            {subTabs.map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => setTab(item.id)}
                className={`shrink-0 rounded-full px-3 py-1.5 text-xs font-semibold transition ${
                  tab === item.id
                    ? 'bg-selected text-ink border border-accent/40'
                    : 'border border-border bg-surface text-ink-secondary hover:bg-canvas-subtle'
                }`}
              >
                {item.label}
              </button>
            ))}
          </div>
        )}
      </div>

      <div key={`${tab}-${refreshKey}`}>{renderTab()}</div>
    </div>
  );
};
