import { useState, useEffect, useRef } from 'react';
import type { GenerationRequest, GenerationDifficulty, GenerationOptions } from '../api/adminApi';
import { generationApi } from '../api/adminApi';
import { adminProfileApi, type AdminProfile } from '../api/adminApi';
import { simulationApi } from '../api/simulationApi';
import type { Category, Skill, ChallengeType } from '../types';
import { MultiSelect } from './common/MultiSelect';
import { Button } from './common/Button';
import { Badge } from './common/Badge';
import { Field } from './common/Field';
import { fieldInput } from '../styles/ui';
import { AlertCircle } from 'lucide-react';
import { AdminAssistedGeneration } from './AdminAssistedGeneration';
import { SkeletonChips, SkeletonLines } from './common/Skeleton';

const ALL_CHALLENGE_TYPES: ChallengeType[] = [
  'SITUATIONAL_QCM',
  'CODE_REVIEW',
  'ARCHITECTURE',
  'SEQUENTIAL_REASONING',
];

const DIFFICULTIES: GenerationDifficulty[] = [
  'JUNIOR',
  'INTERMEDIATE',
  'ADVANCED',
];

const MIN_COUNT = 1;
const MAX_COUNT = 10;
const DEFAULT_COUNT = 3;

/**
 * Valide la saisie texte du nombre de questions.
 * Retourne un entier compris entre 1 et 10, ou null si la saisie est vide ou invalide.
 */
const parseCount = (raw: string): number | null => {
  const trimmed = raw.trim();
  if (!/^\d+$/.test(trimmed)) return null;
  const value = Number(trimmed);
  return value >= MIN_COUNT && value <= MAX_COUNT ? value : null;
};

export const AdminGeneration = () => {
  const [profiles, setProfiles] = useState<AdminProfile[]>([]);
  const [profilesLoading, setProfilesLoading] = useState(true);
  const [profileCategories, setProfileCategories] = useState<Category[]>([]);
  const [categoriesLoading, setCategoriesLoading] = useState(false);
  const [categoriesError, setCategoriesError] = useState<string | null>(null);
  const categoryRequest = useRef(0);
  const [skills, setSkills] = useState<Skill[]>([]);
  const [taxonomyLoading, setTaxonomyLoading] = useState(true);
  const [options, setOptions] = useState<GenerationOptions | null>(null);
  const [optionsError, setOptionsError] = useState<string | null>(null);
  const [optionsLoading, setOptionsLoading] = useState(true);
  const [providerId, setProviderId] = useState('');
  const [modelId, setModelId] = useState('');
  const [mode, setMode] = useState<'api' | 'assist'>('api');

  const [form, setForm] = useState<GenerationRequest>({
    profileIds: [],
    categoryIds: [],
    skillIds: [],
    difficulty: 'INTERMEDIATE',
    type: 'SITUATIONAL_QCM',
    count: DEFAULT_COUNT,
    instructions: '',
  });

  // Saisie du nombre de questions conservée en texte : permet de vider temporairement
  // le champ pendant l'édition et évite d'imposer un « 0 » non significatif (ex. « 05 »).
  const [countInput, setCountInput] = useState<string>(String(DEFAULT_COUNT));

  type Result =
    | { kind: 'loading' }
    | { kind: 'idle' }
    | { kind: 'done'; report: Awaited<ReturnType<typeof generationApi.generate>> }
    | { kind: 'error'; status: number; message: string; request: GenerationRequest };

  const [result, setResult] = useState<Result>({ kind: 'idle' });

  useEffect(() => {
    const loadProfiles = adminProfileApi.getProfiles().then(setProfiles).finally(() => setProfilesLoading(false));
    const loadTaxonomy = simulationApi.getSkills().then(setSkills).finally(() => setTaxonomyLoading(false));
    const loadOptions = generationApi
      .options()
      .then((opts) => {
        const preferred =
          opts.providers.find((p) => p.id === opts.defaultProvider) ?? opts.providers[0];
        setOptions(opts);
        setProviderId(preferred?.id ?? '');
        setModelId(preferred?.models[0] ?? '');
      })
      .catch(() =>
        setOptionsError('Catalogue des fournisseurs indisponible : vérifiez la configuration serveur.')
      )
      .finally(() => setOptionsLoading(false));

    let cancelled = false;
    Promise.all([loadProfiles, loadTaxonomy, loadOptions]).catch(() => {
      if (!cancelled) {
        setProfiles([]);
        setSkills([]);
      }
    });
    return () => { cancelled = true; };
  }, []);

  const selectOptions = <T extends { id: number; name: string }>(items: T[]) =>
    items.map((item) => ({ id: item.id, name: item.name }));

  const dataReady = !profilesLoading && !taxonomyLoading;
  const selectedProvider = options?.providers.find((p) => p.id === providerId);
  const providerModels = selectedProvider?.models ?? [];
  const isGenerating = result.kind === 'loading';

  const countValue = parseCount(countInput);
  const selectedProfile = profiles.find((p) => p.id === (form.profileIds ?? [])[0]);

  // Paramètres minimums : type, difficulté, nombre (1–10), au moins un profil et une catégorie.
  const missingFields: string[] = [];
  if (!ALL_CHALLENGE_TYPES.includes(form.type)) missingFields.push('le type de question');
  if (!DIFFICULTIES.includes(form.difficulty)) missingFields.push('la difficulté');
  if (countValue === null) missingFields.push(`le nombre de questions (${MIN_COUNT} à ${MAX_COUNT})`);
  if ((form.profileIds ?? []).length === 0) missingFields.push('au moins un profil');
  if ((form.categoryIds ?? []).length === 0) missingFields.push('au moins une catégorie');
  if ((form.skillIds ?? []).length === 0) missingFields.push('au moins une compétence');
  if (optionsError !== null || optionsLoading) missingFields.push('le catalogue des fournisseurs');
  else if (!selectedProvider) missingFields.push('un fournisseur de génération valide');
  else if (!selectedProvider.configured) missingFields.push('un fournisseur de génération configuré');
  else if (modelId === '') missingFields.push('un modèle de génération');

  const formValid = dataReady && options !== null && missingFields.length === 0;

  const setField = <K extends keyof GenerationRequest>(key: K, value: GenerationRequest[K]) => {
    setForm((prev) => ({ ...prev, [key]: value }));
    if (result.kind === 'error') {
      setResult({ kind: 'idle' });
    }
  };

  const handleProviderChange = (id: string) => {
    setProviderId(id);
    const next = options?.providers.find((p) => p.id === id);
    setModelId(next?.models[0] ?? '');
    if (result.kind === 'error') {
      setResult({ kind: 'idle' });
    }
  };

  const handleCountChange = (raw: string) => {
    // Chiffres uniquement, sans zéros non significatifs ; la chaîne vide reste possible
    // le temps de la saisie et sera refusée par la validation avant envoi.
    const next = raw.replace(/[^\d]/g, '').replace(/^0+(?=\d)/, '');
    setCountInput(next);
    if (result.kind === 'error') {
      setResult({ kind: 'idle' });
    }
  };

  const loadProfileCategories = (profileId: number) => {
    const request = ++categoryRequest.current;
    setProfileCategories([]);
    setCategoriesError(null);
    setCategoriesLoading(true);
    adminProfileApi
      .getProfileCategories(profileId)
      .then((loaded) => {
        if (categoryRequest.current === request) setProfileCategories(loaded);
      })
      .catch(() => {
        if (categoryRequest.current === request) {
          setCategoriesError('Impossible de charger les catégories de ce profil.');
        }
      })
      .finally(() => {
        if (categoryRequest.current === request) setCategoriesLoading(false);
      });
  };

  const handleProfileChange = (ids: number[]) => {
    const profileId = ids[0];
    setForm((prev) => ({
      ...prev,
      profileIds: profileId === undefined ? [] : [profileId],
      categoryIds: [],
    }));
    if (result.kind === 'error') setResult({ kind: 'idle' });
    if (profileId === undefined) {
      categoryRequest.current += 1;
      setProfileCategories([]);
      setCategoriesError(null);
      setCategoriesLoading(false);
      return;
    }
    loadProfileCategories(profileId);
  };

  const handleGenerate = async () => {
    const count = parseCount(countInput);
    // Aucune requête n'est envoyée si le formulaire est invalide ou déjà en cours de génération.
    if (!formValid || count === null || isGenerating) return;
    const request: GenerationRequest = { ...form, count, provider: providerId, model: modelId };
    setResult({ kind: 'loading' });
    try {
      const report = await generationApi.generate(request);
      setResult({ kind: 'done', report });
    } catch (err) {
      const { status, message } = generationApi.mapError(err);
      setResult({ kind: 'error', status, message, request });
    }
  };

  const counterHint = (ids: number[]) =>
    ids.length === 0 ? 'Aucune sélection : ce critère ne filtrera pas.' : `${ids.length} sélectionné(s)`;

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4">
        <div>
          <h2 className="font-serif text-2xl font-bold text-navy-900">Génération automatique</h2>
          <p className="text-sm text-ink-secondary mt-1">
            Générez des questions en brouillon en choisissant le fournisseur et le modèle.
          </p>
        </div>
      </div>

      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          onClick={() => setMode('api')}
          className={`px-4 py-2 rounded-xl text-sm font-semibold transition ${
            mode === 'api'
              ? 'bg-navy-900 dark:bg-navy-800 text-white'
              : 'bg-surface border border-border text-ink-secondary hover:bg-canvas-subtle'
          }`}
        >
          Génération par API
        </button>
        <button
          type="button"
          onClick={() => setMode('assist')}
          className={`px-4 py-2 rounded-xl text-sm font-semibold transition ${
            mode === 'assist'
              ? 'bg-navy-900 dark:bg-navy-800 text-white'
              : 'bg-surface border border-border text-ink-secondary hover:bg-canvas-subtle'
          }`}
        >
          Génération assistée (LLM externe)
        </button>
      </div>

      {mode === 'api' && (
        <>
      <div className="bg-surface rounded-2xl p-6 border border-border shadow-panel space-y-4">
        <div>
          <h3 className="font-serif font-bold text-lg text-navy-900">Fournisseur et modèle</h3>
          <p className="text-xs text-ink-muted mt-1">
            Moteur de génération de cette demande : modifiable à chaque génération, sans redémarrage.
          </p>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          <Field label="Fournisseur">
            <select
              value={providerId}
              onChange={(e) => handleProviderChange(e.target.value)}
              className={fieldInput}
            >
              {(options?.providers ?? []).map((p) => (
                <option key={p.id} value={p.id} disabled={!p.configured}>
                  {p.label}
                  {p.configured ? '' : ' (non configuré)'}
                </option>
              ))}
            </select>
          </Field>

          <Field label="Modèle">
            <select
              value={modelId}
              onChange={(e) => setModelId(e.target.value)}
              className={fieldInput}
              disabled={providerModels.length === 0}
            >
              {providerModels.map((m) => (
                <option key={m} value={m}>{m}</option>
              ))}
            </select>
          </Field>
        </div>
        {selectedProvider && !selectedProvider.configured && (
          <p className="text-xs text-danger">
            Fournisseur non configuré côté serveur : génération impossible avec lui.
          </p>
        )}
        {optionsError && <p className="text-xs text-danger">{optionsError}</p>}
      </div>

      {profilesLoading || taxonomyLoading ? (
        <div className="bg-card rounded border-2 border-border shadow-panel p-6 text-sm text-ink-secondary">
          <SkeletonLines label="Chargement des données administratives…" rows={4} />
        </div>
      ) : (
        <div className="bg-surface rounded-2xl p-6 border border-border shadow-panel space-y-6">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
            <Field label="Type de question">
              <select
                value={form.type}
                onChange={(e) => setField('type', e.target.value as ChallengeType)}
                className={fieldInput}
              >
                {ALL_CHALLENGE_TYPES.map((t) => (
                  <option key={t} value={t}>{t}</option>
                ))}
              </select>
            </Field>

            <Field label="Difficulté">
              <select
                value={form.difficulty}
                onChange={(e) => setField('difficulty', e.target.value as GenerationDifficulty)}
                className={fieldInput}
              >
                {DIFFICULTIES.map((d) => (
                  <option key={d} value={d}>{d}</option>
                ))}
              </select>
            </Field>
          </div>

          <Field label={`Nombre de questions (${MIN_COUNT} à ${MAX_COUNT})`}>
            <input
              type="number"
              min={MIN_COUNT}
              max={MAX_COUNT}
              required
              value={countInput}
              onChange={(e) => handleCountChange(e.target.value)}
              className={fieldInput}
            />
          </Field>

          <div className="border-t border-border-subtle pt-4 space-y-4">
            <h3 className="font-serif font-bold text-lg text-navy-900">Critères de sélection</h3>

            <MultiSelect
              label="Profils métier"
              options={selectOptions(profiles)}
              selectedIds={form.profileIds ?? []}
              onChange={handleProfileChange}
              emptyMessage="Aucun profil actif disponible."
              single
            />
            {profiles.length > 0 && (!form.profileIds || form.profileIds.length === 0) && (
              <p className="text-xs text-ink-muted">
                Sélection obligatoire : au moins un profil de référence pour orienter la génération.
              </p>
            )}

            {!selectedProfile && (
              <p className="text-xs text-ink-muted">
                Sélectionnez un profil pour afficher ses catégories.
              </p>
            )}
            {categoriesLoading && (
              <SkeletonChips label="Chargement des catégories…" count={6} />
            )}
            {categoriesError && (
              <div className="space-y-2">
                <p className="text-xs text-danger">{categoriesError}</p>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => selectedProfile && loadProfileCategories(selectedProfile.id)}
                >
                  Réessayer
                </Button>
              </div>
            )}
            {!categoriesLoading && !categoriesError && selectedProfile && profileCategories.length === 0 && (
              <p className="text-xs text-ink-muted">
                Aucune catégorie associée à ce profil (associations ajoutées par migration)
              </p>
            )}
            {!categoriesLoading && !categoriesError && profileCategories.length > 0 && (
              <>
                <MultiSelect
                  label="Catégories"
                  options={selectOptions(profileCategories)}
                  selectedIds={form.categoryIds ?? []}
                  onChange={(ids) => setField('categoryIds', ids)}
                  emptyMessage="Aucune catégorie disponible."
                />
                {(form.categoryIds ?? []).length === 0 && (
                  <p className="text-xs text-ink-muted">
                    Sélection obligatoire : au moins une catégorie pour cadrer la génération.
                  </p>
                )}
              </>
            )}

            <MultiSelect
              label="Compétences"
              options={selectOptions(skills)}
              selectedIds={form.skillIds ?? []}
              onChange={(ids) => setField('skillIds', ids)}
              emptyMessage="Aucune compétence disponible."
            />
            {skills.length > 0 && (form.skillIds ?? []).length === 0 && (
              <p className="text-xs text-ink-muted">
                Sélection obligatoire : au moins une compétence par question pour sa validation et son usage en simulation.
              </p>
            )}
          </div>

          <Field label="Instructions complémentaires (facultatif)">
            <textarea
              value={form.instructions}
              onChange={(e) => setField('instructions', e.target.value)}
              placeholder="Précisions facultatives pour le fournisseur de génération..."
              className={fieldInput}
              rows={3}
            />
          </Field>

          {!formValid && missingFields.length > 0 && (
            <p className="text-xs text-ink-muted">
              Renseignez {missingFields.join(', ')} pour activer la génération.
            </p>
          )}

          <div className="flex justify-end gap-3 pt-2">
            <Button
              type="button"
              variant="primary"
              onClick={handleGenerate}
              disabled={!formValid}
              loading={isGenerating}
            >
              Générer les questions
            </Button>
          </div>
        </div>
      )}
        </>
      )}

      {mode === 'assist' && <AdminAssistedGeneration />}

      {mode === 'api' && result.kind === 'done' && (
        <div className="bg-card rounded border-2 border-border shadow-panel p-6 space-y-5">
          <div className="flex items-start gap-3">
            <Badge variant="success" size="md" dot>
              {(result.report.executed.created ?? 0).toString()}
            </Badge>
            <div className="flex-1">
              <p className="font-semibold text-ink">
                {(result.report.executed.created ?? 0) === (result.report.planned.created ?? 0)
                  ? `Génération terminée : ${result.report.executed.created} question(s) créée(s).`
                  : `Partiel : ${result.report.executed.created} question(s) créée(s) sur ${result.report.planned.created ?? 0} demandée(s).`}
              </p>
              <p className="text-sm text-ink-secondary mt-1">
                Les questions générées sont enregistrées en brouillon (DRAFT). Elles ne sont pas publiées automatiquement.
              </p>
            </div>
          </div>

          {result.report.duplicates && result.report.duplicates.length > 0 && (
            <section className="border-t border-border-subtle pt-4 space-y-3">
              <h3 className="font-serif font-bold text-base text-navy-900">Doublons détectés</h3>
              <ul className="space-y-2 text-sm">
                {result.report.duplicates.map((d) => (
                  <li key={`${d.index}-${d.externalIdOrTitle}`} className="flex gap-3 text-ink-secondary">
                    <span className="font-mono text-ink-muted w-12 shrink-0">#{d.index}</span>
                    <span>
                      « {d.externalIdOrTitle} » existe déjà (#{d.existingId} — {d.existingTitle}).
                    </span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          {result.report.warnings && result.report.warnings.length > 0 && (
            <section className="border-t border-border-subtle pt-4 space-y-3">
              <h3 className="font-serif font-bold text-base text-navy-900">Avertissements</h3>
              <ul className="space-y-2 text-sm">
                {result.report.warnings.map((w) => (
                  <li key={`${w.index}-${w.externalIdOrTitle}`} className="flex gap-3 text-ink-secondary">
                    <span className="font-mono text-ink-muted w-12 shrink-0">#{w.index}</span>
                    <span>{w.externalIdOrTitle} — {w.message}</span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          {result.report.errors && result.report.errors.length > 0 && (
            <section className="border-t border-border-subtle pt-4 space-y-3">
              <h3 className="font-serif font-bold text-base text-navy-900">Erreurs d’import</h3>
              <ul className="space-y-2 text-sm">
                {result.report.errors.map((e) => (
                  <li key={`${e.index}-${e.externalIdOrTitle}`} className="flex gap-3 text-ink-secondary">
                    <span className="font-mono text-ink-muted w-12 shrink-0">#{e.index}</span>
                    <span>{e.externalIdOrTitle} — {e.reason}</span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          <div className="flex justify-end gap-3 pt-2">
            <Button type="button" variant="secondary" onClick={() => setResult({ kind: 'idle' })}>
              Nouvelle génération
            </Button>
          </div>
        </div>
      )}

      {mode === 'api' && result.kind === 'error' && (
        <div className="bg-danger-soft border-2 border-danger-border rounded-2xl p-5 text-sm space-y-3 shadow-[0_2px_10px_rgba(172,59,97,0.08)]">
          <div className="flex items-start gap-3">
            <AlertCircle className="w-5 h-5 text-danger shrink-0 mt-0.5" />
            <div>
              <p className="font-semibold text-danger">Génération échouée</p>
              <p className="text-ink-secondary mt-1">{result.message}</p>
              <p className="text-xs text-ink-muted mt-2">
                Votre configuration a été conservée. Corrigez le paramètre si besoin puis réessayez.
              </p>
            </div>
          </div>

          {result.request.skillIds && result.request.skillIds.length === 0 && (
            <p className="text-xs text-ink-muted">{counterHint(result.request.skillIds)}</p>
          )}

          <div className="flex justify-end gap-3 pt-2">
            <Button type="button" variant="secondary" onClick={() => setResult({ kind: 'idle' })}>
              Masquer l’erreur
            </Button>
            <Button
              type="button"
              variant="primary"
              onClick={handleGenerate}
              disabled={!formValid}
              loading={isGenerating}
            >
              Réessayer
            </Button>
          </div>
        </div>
      )}
    </div>
  );
};
