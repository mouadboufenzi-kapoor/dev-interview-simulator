import { useState, useEffect } from 'react';
import { adminProfileApi } from '../api/adminApi';
import type { AdminPlacementPositions, AdminProfile } from '../api/adminApi';
import type { Category } from '../types';
import { Button } from './common/Button';
import { fieldInputSmall, fieldLabel, panel, panelToolbar, panelForm, emptyState } from '../styles/ui';
import { IconButton } from './common/IconButton';
import { Badge } from './common/Badge';
import { Plus, Edit2, Trash2 } from 'lucide-react';
import { Pagination } from './common/Pagination';
import { SkeletonLines } from './common/Skeleton';

const ALL_TYPES = ['SITUATIONAL_QCM', 'PROBLEM_SOLVING', 'CODE_REVIEW', 'ARCHITECTURE', 'SEQUENTIAL_REASONING'];
const FROZEN_PROFILE_CODES = ['DEVELOPER', 'DEVOPS_CLOUD'];
const PAGE_SIZE = 8;
const DIFFICULTIES = ['JUNIOR', 'INTERMEDIATE', 'ADVANCED'];
const MAX_POSITIONS = 10;

const emptyForm = {
  code: '',
  name: '',
  description: '',
  allowedTypes: [] as string[],
  displayOrder: 0,
  announced: false,
  generationGuidelines: ''
};

type PositionDraft = {
  difficulty: string;
  challengeType: string;
  category: string;
};

const apiMessage = (error: unknown, fallback: string): string => {
  const response = (error as { response?: { data?: { message?: string } } }).response;
  return response?.data?.message || fallback;
};

export const AdminProfilePanel = () => {
  const [profiles, setProfiles] = useState<AdminProfile[]>([]);
  const [loading, setLoading] = useState(true);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [statusError, setStatusError] = useState<string | null>(null);
  const [page, setPage] = useState(0);
  const [placement, setPlacement] = useState<AdminPlacementPositions | null>(null);
  const [placementDraft, setPlacementDraft] = useState<PositionDraft[]>([]);
  const [profileCategories, setProfileCategories] = useState<Category[]>([]);
  const [placementLoading, setPlacementLoading] = useState(false);
  const [placementSaving, setPlacementSaving] = useState(false);
  const [placementError, setPlacementError] = useState<string | null>(null);

  const editingProfile = profiles.find(profile => profile.id === editingId);
  const codeLocked = editingProfile !== undefined && FROZEN_PROFILE_CODES.includes(editingProfile.code);
  const displaySettingsLocked = editingProfile !== undefined && editingProfile.code === 'DEVELOPER';
  const guidelinesTooLong = form.generationGuidelines.length > 2000;
  const developerPositionsLocked = editingProfile !== undefined && editingProfile.code === 'DEVELOPER';
  const profileAllowedTypes = editingProfile?.allowedTypes ?? [];
  const typeOptions = profileAllowedTypes.length === 0
    ? ALL_TYPES
    : ALL_TYPES.filter(type => profileAllowedTypes.includes(type));
  const pageCount = Math.max(1, Math.ceil(profiles.length / PAGE_SIZE));
  const currentPage = Math.min(page, pageCount - 1);
  const visibleProfiles = profiles.slice(
    currentPage * PAGE_SIZE,
    currentPage * PAGE_SIZE + PAGE_SIZE
  );

  const loadProfiles = async () => {
    setLoading(true);
    try {
      setProfiles(await adminProfileApi.getProfiles());
    } catch {
      setProfiles([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadProfiles();
  }, []);

  const loadPlacement = async (profileId: number) => {
    setPlacementLoading(true);
    setPlacementError(null);
    try {
      const [loaded, categories] = await Promise.all([
        adminProfileApi.getPlacementPositions(profileId),
        adminProfileApi.getProfileCategories(profileId)
      ]);
      setPlacement(loaded);
      setProfileCategories(categories);
      setPlacementDraft(loaded.positions.map(position => ({
        difficulty: position.difficulty,
        challengeType: position.challengeType,
        category: position.categories[0]?.name ?? ''
      })));
    } catch {
      setPlacement(null);
      setProfileCategories([]);
      setPlacementDraft([]);
      setPlacementError('Impossible de charger les positions du mini-test.');
    } finally {
      setPlacementLoading(false);
    }
  };

  const resetPlacement = () => {
    setPlacement(null);
    setPlacementDraft([]);
    setProfileCategories([]);
    setPlacementError(null);
  };

  const openCreate = () => {
    setEditingId(null);
    setForm(emptyForm);
    setCreating(true);
    setError(null);
    setStatusError(null);
    resetPlacement();
  };

  const openEdit = (profile: AdminProfile) => {
    setCreating(false);
    setEditingId(profile.id);
    setForm({
      code: profile.code,
      name: profile.name,
      description: profile.description || '',
      allowedTypes: profile.allowedTypes ?? [],
      displayOrder: profile.displayOrder ?? 0,
      announced: profile.announced ?? false,
      generationGuidelines: profile.generationGuidelines ?? ''
    });
    setError(null);
    setStatusError(null);
    void loadPlacement(profile.id);
  };

  const closeForm = () => {
    setCreating(false);
    setEditingId(null);
    setForm(emptyForm);
    setError(null);
    resetPlacement();
  };

  const toggleAllowedType = (type: string) => {
    setForm(prev => ({
      ...prev,
      allowedTypes: prev.allowedTypes.includes(type)
        ? prev.allowedTypes.filter(t => t !== type)
        : [...prev.allowedTypes, type]
    }));
  };

  const handleSave = async () => {
    if (!form.code.trim() || !form.name.trim() || guidelinesTooLong) return;
    setSaving(true);
    setError(null);
    try {
      const request = {
        code: form.code.trim(),
        name: form.name.trim(),
        description: form.description.trim() || undefined,
        allowedTypes: form.allowedTypes,
        displayOrder: form.displayOrder,
        announced: form.announced,
        generationGuidelines: form.generationGuidelines.trim()
      };
      if (editingId) {
        await adminProfileApi.updateProfile(editingId, request);
      } else {
        await adminProfileApi.createProfile(request);
      }
      closeForm();
      loadProfiles();
    } catch (err: any) {
      setError(err.response?.data?.message || 'Erreur lors de la sauvegarde du profil.');
    } finally {
      setSaving(false);
    }
  };

  const handleToggleActive = async (profile: AdminProfile) => {
    setStatusError(null);
    try {
      await adminProfileApi.setActive(profile.id, !profile.active);
      loadProfiles();
    } catch (error) {
      setStatusError(
        `${profile.name} (${profile.code}) : ${apiMessage(error, "Erreur lors du changement d'état du profil.")}`
      );
    }
  };

  const addPlacementPosition = () => {
    if (placementDraft.length >= MAX_POSITIONS) return;
    setPlacementDraft(previous => [
      ...previous,
      {
        difficulty: 'JUNIOR',
        challengeType: typeOptions[0] ?? 'SITUATIONAL_QCM',
        category: profileCategories[0]?.name ?? ''
      }
    ]);
  };

  const removePlacementPosition = (index: number) => {
    setPlacementDraft(previous => previous.length <= 1
      ? previous
      : previous.filter((_, rowIndex) => rowIndex !== index));
  };

  const updatePlacementPosition = (index: number, patch: Partial<PositionDraft>) => {
    setPlacementDraft(previous => previous.map((row, rowIndex) => (
      rowIndex === index ? { ...row, ...patch } : row)));
  };

  const savedPositionCount = (row: PositionDraft, index: number) => {
    const loaded = placement?.positions.find(position =>
      position.displayOrder === index + 1
      && position.difficulty === row.difficulty
      && position.categories.length === 1
      && position.categories[0].name === row.category
    );
    return loaded?.categories[0] ?? null;
  };

  const handleSavePlacement = async () => {
    if (editingId === null) return;
    if (placementDraft.some(row => !row.category)) {
      setPlacementError('Choisissez une catégorie pour chaque position.');
      return;
    }
    setPlacementSaving(true);
    setPlacementError(null);
    try {
      const saved = await adminProfileApi.replacePlacementPositions(editingId, {
        positions: placementDraft.map(row => ({
          difficulty: row.difficulty,
          challengeType: row.challengeType,
          categories: [row.category]
        }))
      });
      setPlacement(saved);
      setPlacementDraft(saved.positions.map(position => ({
        difficulty: position.difficulty,
        challengeType: position.challengeType,
        category: position.categories[0]?.name ?? ''
      })));
    } catch (error) {
      setPlacementError(apiMessage(error, "Erreur lors de l'enregistrement des positions."));
    } finally {
      setPlacementSaving(false);
    }
  };

  return (
    <div className={panel}>
      <div className={panelToolbar}>
        <Button onClick={openCreate} variant="secondary" leftIcon={<Plus className="w-4 h-4" />}>
          Nouveau profil
        </Button>
      </div>

      {statusError && (
        <p
          role="alert"
          className="mx-4 mt-4 rounded border-2 border-danger-border bg-danger-soft px-4 py-3 text-sm text-danger"
        >
          {statusError}
        </p>
      )}

      {(creating || editingId) && (
        <div className={panelForm}>
          {creating && (
            <p className="text-xs text-ink-muted">
              Le profil sera créé inactif ; activez-le après avoir défini ses positions.
            </p>
          )}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <label className="block space-y-1.5">
              <span className={fieldLabel}>Code</span>
              <input
                value={form.code}
                onChange={e => setForm({ ...form, code: e.target.value })}
                placeholder="Ex. BACKEND"
                disabled={codeLocked}
                title={codeLocked ? 'Le code de ce profil ne peut pas être modifié' : undefined}
                className={`${fieldInputSmall} disabled:cursor-not-allowed disabled:opacity-60`}
              />
            </label>
            <label className="block space-y-1.5">
              <span className={fieldLabel}>Nom</span>
              <input
                value={form.name}
                onChange={e => setForm({ ...form, name: e.target.value })}
                placeholder="Ex. Backend"
                className={fieldInputSmall}
              />
            </label>
          </div>
          <label className="block space-y-1.5">
            <span className={fieldLabel}>Description</span>
            <textarea
              value={form.description}
              onChange={e => setForm({ ...form, description: e.target.value })}
              rows={2}
              className={fieldInputSmall}
            />
          </label>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <label className="block space-y-1.5">
              <span className={fieldLabel}>Ordre d'affichage</span>
              <input
                type="number"
                min={0}
                value={form.displayOrder}
                onChange={e => setForm({ ...form, displayOrder: Math.max(0, Number(e.target.value) || 0) })}
                disabled={displaySettingsLocked}
                title={displaySettingsLocked ? "L'ordre d'affichage du profil Développeur n'est pas modifiable" : undefined}
                className={`${fieldInputSmall} disabled:cursor-not-allowed disabled:opacity-60`}
              />
            </label>
            <label className="flex items-center gap-2 pt-6">
              <input
                type="checkbox"
                checked={form.announced}
                onChange={e => setForm({ ...form, announced: e.target.checked })}
                disabled={displaySettingsLocked}
                title={displaySettingsLocked ? "L'annonce du profil Développeur n'est pas modifiable" : undefined}
                className="h-4 w-4 disabled:cursor-not-allowed disabled:opacity-60"
              />
              <span className={fieldLabel}>Profil annoncé</span>
            </label>
          </div>
          <label className="block space-y-1.5">
            <span className={fieldLabel}>Consignes de génération</span>
            <textarea
              value={form.generationGuidelines}
              onChange={e => setForm({ ...form, generationGuidelines: e.target.value })}
              rows={4}
              className={fieldInputSmall}
            />
            <span className={`text-xs ${guidelinesTooLong ? 'text-danger' : 'text-ink-muted'}`}>
              {form.generationGuidelines.length}/2000
            </span>
            {guidelinesTooLong && (
              <span className="text-xs text-danger">Les consignes ne peuvent pas dépasser 2000 caractères.</span>
            )}
          </label>
          <div className="space-y-1.5">
            <span className={fieldLabel}>Types de challenges autorisés</span>
            <p className="text-xs text-ink-muted">Aucun type coché = tous les types autorisés.</p>
            <div className="flex flex-wrap gap-2">
              {ALL_TYPES.map(type => {
                const isSelected = form.allowedTypes.includes(type);
                return (
                  <button
                    key={type}
                    type="button"
                    onClick={() => toggleAllowedType(type)}
                    className={`px-3 py-2 rounded-xl border text-sm transition cursor-pointer focus-visible:ring-2 focus-visible:ring-navy-900 focus-visible:ring-offset-2 focus-visible:ring-offset-white dark:focus-visible:ring-offset-canvas ${
                      isSelected
                        ? 'bg-navy-100 border-navy-900 text-navy-900 font-semibold'
                        : 'bg-surface border-border text-ink-secondary hover:bg-canvas-subtle'
                    }`}
                  >
                    {type}
                  </button>
                );
              })}
            </div>
          </div>
          {editingId !== null && (
            <div className="space-y-3 border-t-2 border-border pt-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className={fieldLabel}>Mini-test — positions</span>
                {placement && (
                  <Badge variant={placement.available ? 'success' : 'default'}>
                    {placement.available ? 'Disponible' : 'Incomplet'}
                  </Badge>
                )}
              </div>
              <p className="text-xs text-ink-muted">
                Une question est tirée par position. Chaque case exige {placement?.positions[0]?.categories[0]?.required ?? 20} questions validées.
              </p>
              {developerPositionsLocked && (
                <p className="text-xs text-ink-muted">
                  Les positions du profil Développeur ne sont pas modifiables.
                </p>
              )}
              {placementLoading ? (
                <SkeletonLines label="Chargement…" rows={4} className="p-6" />
              ) : (
                <>
                  {placement?.warnings.map(warning => (
                    <p key={warning} className="text-xs text-ink-secondary">• {warning}</p>
                  ))}
                  <div className="space-y-2">
                    {placementDraft.map((row, index) => {
                      const count = savedPositionCount(row, index);
                      return (
                        <div
                          key={index}
                          className="grid grid-cols-1 gap-2 md:grid-cols-[1.5rem_1fr_1fr_1.3fr_4.5rem_2rem] md:items-center"
                        >
                          <span className="font-mono text-xs text-ink-muted">{index + 1}</span>
                          <select
                            value={row.difficulty}
                            onChange={e => updatePlacementPosition(index, { difficulty: e.target.value })}
                            disabled={developerPositionsLocked}
                            className={fieldInputSmall}
                          >
                            {DIFFICULTIES.map(difficulty => (
                              <option key={difficulty} value={difficulty}>{difficulty}</option>
                            ))}
                          </select>
                          <select
                            value={row.challengeType}
                            onChange={e => updatePlacementPosition(index, { challengeType: e.target.value })}
                            disabled={developerPositionsLocked}
                            className={fieldInputSmall}
                          >
                            {typeOptions.map(type => (
                              <option key={type} value={type}>{type}</option>
                            ))}
                          </select>
                          <select
                            value={row.category}
                            onChange={e => updatePlacementPosition(index, { category: e.target.value })}
                            disabled={developerPositionsLocked}
                            className={fieldInputSmall}
                          >
                            {profileCategories.length === 0 && (
                              <option value="">Aucune catégorie rattachée</option>
                            )}
                            {profileCategories.map(category => (
                              <option key={category.id} value={category.name}>{category.name}</option>
                            ))}
                          </select>
                          <span className={`text-xs ${count?.missing ? 'text-danger' : 'text-ink-muted'}`}>
                            {count ? `${count.count}/${count.required}` : '—'}
                          </span>
                          <button
                            type="button"
                            onClick={() => removePlacementPosition(index)}
                            disabled={developerPositionsLocked || placementDraft.length <= 1}
                            title="Retirer la position"
                            className="justify-self-end rounded-lg border border-border p-1.5 text-ink-muted transition hover:bg-canvas-subtle hover:text-danger disabled:cursor-not-allowed disabled:opacity-40"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      );
                    })}
                  </div>
                  {placementError && <p className="text-sm text-danger">{placementError}</p>}
                  <div className="flex flex-wrap justify-end gap-3">
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={addPlacementPosition}
                      disabled={developerPositionsLocked || placementDraft.length >= MAX_POSITIONS}
                    >
                      Ajouter une position
                    </Button>
                    <Button
                      variant="primary"
                      size="sm"
                      onClick={handleSavePlacement}
                      disabled={developerPositionsLocked || placementSaving || placementDraft.length === 0}
                    >
                      {placementSaving ? 'Enregistrement...' : 'Enregistrer les positions'}
                    </Button>
                  </div>
                </>
              )}
            </div>
          )}
          {error && (
            <p className="text-sm text-danger">{error}</p>
          )}
          <div className="flex justify-end gap-3">
            <Button variant="secondary" size="sm" onClick={closeForm} disabled={saving}>
              Annuler
            </Button>
            <Button
              variant="primary"
              size="sm"
              onClick={handleSave}
              disabled={saving || !form.code.trim() || !form.name.trim() || guidelinesTooLong}
            >
              {saving ? 'Sauvegarde...' : editingId ? 'Enregistrer' : 'Créer'}
            </Button>
          </div>
        </div>
      )}

      {loading ? (
        <SkeletonLines label="Chargement…" rows={4} className="p-6" />
      ) : profiles.length === 0 ? (
        <div className={emptyState}>Aucun profil pour le moment.</div>
      ) : (
        <div className="divide-y divide-border-subtle">
          {visibleProfiles.map(profile => (
            <div key={profile.id} className="px-6 py-4 flex items-center justify-between gap-4">
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-semibold text-ink">{profile.name}</span>
                  <span className="font-mono text-xs text-ink-muted">{profile.code}</span>
                  <Badge variant={profile.active ? 'success' : 'default'}>
                    {profile.active ? 'Actif' : 'Inactif'}
                  </Badge>
                </div>
                {profile.description && (
                  <p className="text-xs text-ink-secondary mt-1">{profile.description}</p>
                )}
              </div>
              <div className="flex gap-2">
                <button
                  onClick={() => handleToggleActive(profile)}
                  disabled={profile.code === 'DEVELOPER' && profile.active}
                  title={
                    profile.code === 'DEVELOPER' && profile.active
                      ? 'Le profil Développeur ne peut pas être désactivé'
                      : profile.active
                        ? 'Désactiver'
                        : 'Activer'
                  }
                  className={`px-3 py-1.5 rounded-lg border text-xs font-semibold transition cursor-pointer focus-visible:ring-2 focus-visible:ring-navy-900 focus-visible:ring-offset-2 focus-visible:ring-offset-white dark:focus-visible:ring-offset-canvas disabled:cursor-not-allowed disabled:opacity-50 disabled:hover:bg-transparent ${
                    profile.active
                      ? 'border-border text-ink-secondary hover:bg-canvas-subtle'
                      : 'border-navy-200 text-navy-900 hover:bg-navy-100'
                  }`}
                >
                  {profile.active ? 'Désactiver' : 'Activer'}
                </button>
                <IconButton
                  onClick={() => openEdit(profile)}
                  title="Modifier"
                >
                  <Edit2 className="w-4 h-4" />
                </IconButton>
              </div>
            </div>
          ))}
        </div>
      )}

      {pageCount > 1 && (
        <div className="flex flex-wrap items-center justify-between gap-3 border-t-2 border-border px-4 py-4 text-xs text-ink-secondary sm:px-6">
          <span>
            {currentPage * PAGE_SIZE + 1}–{Math.min((currentPage + 1) * PAGE_SIZE, profiles.length)} sur {profiles.length}
          </span>
          <Pagination page={currentPage} pageCount={pageCount} onPageChange={setPage} />
        </div>
      )}
    </div>
  );
};
