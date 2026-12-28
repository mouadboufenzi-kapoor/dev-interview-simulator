import { useEffect, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import {
  qualityApi,
  type QualityQuestion,
  type QualityReason,
  type QualityScanResult,
  type QualitySummary,
} from '../api/adminApi';
import { emptyState, filterSelect, panel, tableHead } from '../styles/ui';
import { DIFFICULTY_LABELS } from '../utils/resultAnalysis';
import type { DifficultyLevel } from '../types';
import { Button } from './common/Button';
import { SkeletonLines } from './common/Skeleton';

const nf = new Intl.NumberFormat('fr-FR');

const REASON_LABELS: Record<QualityReason, string> = {
  LONGEST_RIGHT: 'Bonne réponse la plus longue',
  MUCH_LONGER_RIGHT: 'Bonne réponse 30 % plus longue',
  CARICATURE: 'Mauvaises réponses caricaturales',
  TOO_EASY_REAL: 'Réussie par 90 % des joueurs',
  TOO_LONG: 'Texte trop long',
  SUSPICIOUS_HARD: 'À vérifier : moins de 15 % de réussite',
};

const REASONS = Object.keys(REASON_LABELS) as QualityReason[];
const LIST_LIMIT = 100;
const PAGE_SIZE = 10;

const scoreTone = (score: number): string =>
  score >= 60
    ? 'bg-danger/10 text-danger border-danger/30'
    : score >= 30
      ? 'bg-accent/10 text-accent-text border-accent/30'
      : 'bg-selected text-ink-secondary border-border-subtle';

const formatDate = (value: string | null): string =>
  value === null
    ? 'Jamais lancé'
    : new Date(value).toLocaleString('fr-FR', {
        day: '2-digit',
        month: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
      });

const difficultyLabel = (value: string): string =>
  DIFFICULTY_LABELS[value as DifficultyLevel] ?? value;

interface SummaryCardProps {
  label: string;
  value: number;
  hint: string;
}

const SummaryCard = ({ label, value, hint }: SummaryCardProps) => (
  <div className="bg-surface rounded-2xl border-[0.5px] border-card-border shadow-panel p-5 space-y-1">
    <p className="text-xs uppercase tracking-wider text-ink-muted font-semibold">{label}</p>
    <p className="font-serif text-3xl font-bold text-navy-900">{nf.format(value)}</p>
    <p className="text-xs text-ink-secondary">{hint}</p>
  </div>
);

interface Props {
  onEdit: (challengeId: number) => void;
}

export const AdminQualityPanel = ({ onEdit }: Props) => {
  const [summary, setSummary] = useState<QualitySummary | null>(null);
  const [questions, setQuestions] = useState<QualityQuestion[] | null>(null);
  const [profile, setProfile] = useState('');
  const [reason, setReason] = useState<QualityReason | ''>('');
  const [page, setPage] = useState(0);
  const [scanning, setScanning] = useState(false);
  const [lastScan, setLastScan] = useState<QualityScanResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let active = true;
    qualityApi
      .getSummary()
      .then((data) => {
        if (active) setSummary(data);
      })
      .catch(() => {
        if (active) setError('Impossible de charger le bilan qualité.');
      });
    return () => {
      active = false;
    };
  }, [version]);

  useEffect(() => {
    let active = true;
    qualityApi
      .getQuestions({ profile: profile || undefined, reason: reason || undefined, limit: LIST_LIMIT })
      .then((data) => {
        if (active) setQuestions(data);
      })
      .catch(() => {
        if (active) setError('Impossible de charger la liste des questions.');
      });
    return () => {
      active = false;
    };
  }, [profile, reason, version]);

  const runScan = async () => {
    setScanning(true);
    setError(null);
    try {
      const result = await qualityApi.scan();
      setLastScan(result);
      setSummary(null);
      setQuestions(null);
      setPage(0);
      setVersion((current) => current + 1);
    } catch {
      setError('Le scan a échoué. Réessaie dans un instant.');
    } finally {
      setScanning(false);
    }
  };

  const changeProfile = (value: string) => {
    setProfile(value);
    setPage(0);
    setQuestions(null);
  };

  const changeReason = (value: QualityReason | '') => {
    setReason(value);
    setPage(0);
    setQuestions(null);
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-ink">Qualité des questions</p>
          <p className="text-xs text-ink-secondary">
            Dernier scan : {formatDate(summary?.scannedAt ?? null)}
            {lastScan && ` · ${nf.format(lastScan.scanned)} questions notées en ${nf.format(lastScan.durationMs)} ms`}
          </p>
        </div>
        <Button
          onClick={runScan}
          loading={scanning}
          disabled={scanning}
          variant="primary"
          leftIcon={<RefreshCw className="w-4 h-4" />}
        >
          Lancer le scan
        </Button>
      </div>

      {error && (
        <div className={`bg-surface rounded-2xl border-[0.5px] border-card-border ${emptyState}`}>{error}</div>
      )}

      {!summary ? (
        <div className="bg-surface rounded-2xl border-[0.5px] border-card-border p-6">
          <SkeletonLines label="Chargement…" rows={3} />
        </div>
      ) : summary.scanned === 0 ? (
        <div className={`bg-surface rounded-2xl border-[0.5px] border-card-border ${emptyState}`}>
          Aucun scan pour l'instant. Lance le premier pour noter toutes les questions.
        </div>
      ) : (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <SummaryCard label="Trop faciles" value={summary.easy} hint="Note de 60 ou plus" />
            <SummaryCard label="Moyennes" value={summary.medium} hint="Note de 30 à 59" />
            <SummaryCard label="Correctes" value={summary.fine} hint="Note sous 30" />
            <SummaryCard label="À vérifier" value={summary.suspicious} hint="Moins de 15 % de réussite" />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className={panel}>
              <table className="w-full text-sm">
                <thead className={tableHead}>
                  <tr>
                    <th className="px-4 py-2 text-left">Raison</th>
                    <th className="px-4 py-2 text-right">Questions</th>
                  </tr>
                </thead>
                <tbody>
                  {REASONS.map((code) => (
                    <tr key={code} className="border-t border-border-subtle">
                      <td className="px-4 py-2 text-ink">{REASON_LABELS[code]}</td>
                      <td className="px-4 py-2 text-right font-mono text-ink">
                        {nf.format(summary.reasons[code] ?? 0)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className={panel}>
              <table className="w-full text-sm">
                <thead className={tableHead}>
                  <tr>
                    <th className="px-4 py-2 text-left">Profil</th>
                    <th className="px-4 py-2 text-right">Notées</th>
                    <th className="px-4 py-2 text-right">Trop faciles</th>
                    <th className="px-4 py-2 text-right">Note moyenne</th>
                  </tr>
                </thead>
                <tbody>
                  {summary.profiles.map((item) => (
                    <tr key={item.code} className="border-t border-border-subtle">
                      <td className="px-4 py-2 text-ink">{item.name}</td>
                      <td className="px-4 py-2 text-right font-mono text-ink">{nf.format(item.scanned)}</td>
                      <td className="px-4 py-2 text-right font-mono text-ink">{nf.format(item.easy)}</td>
                      <td className="px-4 py-2 text-right font-mono text-ink">{nf.format(item.averageScore)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-sm font-semibold text-ink-secondary">Questions à retravailler :</span>
              <select
                value={profile}
                onChange={(event) => changeProfile(event.target.value)}
                className={filterSelect}
                aria-label="Filtrer par profil"
              >
                <option value="">Tous les profils</option>
                {summary.profiles.map((item) => (
                  <option key={item.code} value={item.code}>
                    {item.name}
                  </option>
                ))}
              </select>
              <select
                value={reason}
                onChange={(event) => changeReason(event.target.value as QualityReason | '')}
                className={filterSelect}
                aria-label="Filtrer par raison"
              >
                <option value="">Toutes les raisons</option>
                {REASONS.map((code) => (
                  <option key={code} value={code}>
                    {REASON_LABELS[code]}
                  </option>
                ))}
              </select>
            </div>

            <div className={panel}>
              {!questions ? (
                <div className="p-6">
                  <SkeletonLines label="Chargement…" rows={4} />
                </div>
              ) : questions.length === 0 ? (
                <p className={emptyState}>Aucune question pour ces filtres.</p>
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-sm">
                    <thead className={tableHead}>
                      <tr>
                        <th className="px-4 py-2 text-left">Note</th>
                        <th className="px-4 py-2 text-left">Question</th>
                        <th className="px-4 py-2 text-left">Raisons</th>
                        <th className="px-4 py-2 text-right">Réussite</th>
                        <th className="px-4 py-2" />
                      </tr>
                    </thead>
                    <tbody>
                      {questions.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE).map((item) => (
                        <tr key={item.id} className="border-t border-border-subtle align-top">
                          <td className="px-4 py-3">
                            <span
                              className={`inline-flex min-w-10 justify-center rounded-full border px-2 py-0.5 font-mono text-xs font-bold ${scoreTone(item.score)}`}
                            >
                              {item.score}
                            </span>
                          </td>
                          <td className="px-4 py-3">
                            <p className="font-semibold text-ink">{item.title}</p>
                            <p className="text-xs text-ink-muted">
                              #{item.id} · {difficultyLabel(item.difficulty)} · {item.profiles.join(', ')}
                            </p>
                          </td>
                          <td className="px-4 py-3">
                            <div className="flex flex-wrap gap-1">
                              {item.reasons.map((code) => (
                                <span
                                  key={code}
                                  className="rounded border border-border-subtle bg-selected px-1.5 py-0.5 text-[11px] text-ink-secondary"
                                >
                                  {REASON_LABELS[code] ?? code}
                                </span>
                              ))}
                            </div>
                          </td>
                          <td className="px-4 py-3 text-right font-mono text-xs text-ink">
                            {item.successRate === null
                              ? '—'
                              : `${nf.format(item.successRate)} % (${nf.format(item.answers)})`}
                          </td>
                          <td className="px-4 py-3 text-right">
                            <button
                              type="button"
                              onClick={() => onEdit(item.id)}
                              className="text-xs font-semibold text-accent-text hover:underline"
                            >
                              Ouvrir
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  {questions.length > PAGE_SIZE && (
                    <div className="flex items-center justify-between gap-2 border-t border-border-subtle px-4 py-2.5">
                      <button
                        type="button"
                        onClick={() => setPage((current) => current - 1)}
                        disabled={page === 0}
                        className="rounded-full border border-border bg-surface px-3 py-1 text-xs font-semibold text-ink-secondary transition hover:bg-canvas-subtle disabled:opacity-40"
                      >
                        ← Précédent
                      </button>
                      <span className="text-xs text-ink-muted">
                        Page {page + 1} / {Math.ceil(questions.length / PAGE_SIZE)}
                      </span>
                      <button
                        type="button"
                        onClick={() => setPage((current) => current + 1)}
                        disabled={(page + 1) * PAGE_SIZE >= questions.length}
                        className="rounded-full border border-border bg-surface px-3 py-1 text-xs font-semibold text-ink-secondary transition hover:bg-canvas-subtle disabled:opacity-40"
                      >
                        Suivant →
                      </button>
                    </div>
                  )}
                </div>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  );
};
