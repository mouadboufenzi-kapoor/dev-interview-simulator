import { useEffect, useState } from 'react';
import { adminCategoryApi, adminProfileApi } from '../api/adminApi';
import type { AdminCategory, AdminProfile } from '../api/adminApi';
import { Button } from './common/Button';
import { Badge } from './common/Badge';
import { IconButton } from './common/IconButton';
import { fieldInputSmall, fieldLabel, panel, panelToolbar, panelForm, emptyState } from '../styles/ui';
import { Plus, Edit2, Trash2 } from 'lucide-react';
import { Pagination } from './common/Pagination';
import { SkeletonLines } from './common/Skeleton';

const emptyForm = { name: '', description: '', profileIds: [] as number[] };
const MAX_NAME_LENGTH = 80;
const MAX_DESCRIPTION_LENGTH = 500;
const PAGE_SIZE = 8;

const apiMessage = (error: unknown, fallback: string): string => {
  const response = (error as { response?: { data?: { message?: string } } }).response;
  return response?.data?.message || fallback;
};

export const AdminCategoriesPanel = () => {
  const [categories, setCategories] = useState<AdminCategory[]>([]);
  const [profiles, setProfiles] = useState<AdminProfile[]>([]);
  const [loading, setLoading] = useState(true);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [page, setPage] = useState(0);

  const nameTooLong = form.name.length > MAX_NAME_LENGTH;
  const descriptionTooLong = form.description.length > MAX_DESCRIPTION_LENGTH;
  const pageCount = Math.max(1, Math.ceil(categories.length / PAGE_SIZE));
  const currentPage = Math.min(page, pageCount - 1);
  const visibleCategories = categories.slice(
    currentPage * PAGE_SIZE,
    currentPage * PAGE_SIZE + PAGE_SIZE
  );

  useEffect(() => {
    let active = true;
    Promise.all([adminCategoryApi.getAll(), adminProfileApi.getProfiles()])
      .then(([loadedCategories, loadedProfiles]) => {
        if (!active) return;
        setCategories(loadedCategories);
        setProfiles(loadedProfiles);
      })
      .catch(() => {
        if (active) setError('Impossible de charger les catégories.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const refresh = async () => {
    const [loadedCategories, loadedProfiles] = await Promise.all([
      adminCategoryApi.getAll(),
      adminProfileApi.getProfiles()
    ]);
    setCategories(loadedCategories);
    setProfiles(loadedProfiles);
  };

  const openCreate = () => {
    setCreating(true);
    setEditingId(null);
    setForm(emptyForm);
    setError(null);
  };

  const openEdit = (category: AdminCategory) => {
    setCreating(false);
    setEditingId(category.id);
    setForm({
      name: category.name,
      description: category.description ?? '',
      profileIds: category.profileIds ?? []
    });
    setError(null);
  };

  const closeForm = () => {
    setCreating(false);
    setEditingId(null);
    setForm(emptyForm);
    setError(null);
  };

  const toggleProfile = (profileId: number) => {
    setForm(previous => ({
      ...previous,
      profileIds: previous.profileIds.includes(profileId)
        ? previous.profileIds.filter(id => id !== profileId)
        : [...previous.profileIds, profileId]
    }));
  };

  const handleSave = async () => {
    if (!form.name.trim() || nameTooLong || descriptionTooLong) return;
    setSaving(true);
    setError(null);
    try {
      const request = {
        name: form.name,
        description: form.description,
        profileIds: form.profileIds
      };
      if (editingId) {
        await adminCategoryApi.update(editingId, request);
      } else {
        await adminCategoryApi.create(request);
      }
      closeForm();
      await refresh();
    } catch (err) {
      setError(apiMessage(err, 'Erreur lors de la sauvegarde de la catégorie.'));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async (category: AdminCategory) => {
    const usage = `${category.challengeCount} question(s) et ${category.placementCount} position(s)`;
    if (!window.confirm(`Supprimer « ${category.name} » ? Utilisation actuelle : ${usage}.`)) return;
    setError(null);
    try {
      await adminCategoryApi.remove(category.id);
      await refresh();
    } catch (err) {
      setError(apiMessage(err, 'Erreur lors de la suppression de la catégorie.'));
    }
  };

  const profileNames = (category: AdminCategory) =>
    profiles
      .filter(profile => category.profileIds.includes(profile.id))
      .map(profile => profile.name)
      .join(', ');

  return (
    <div className={panel}>
      <div className={panelToolbar}>
        <Button onClick={openCreate} variant="secondary" leftIcon={<Plus className="w-4 h-4" />}>
          Nouvelle catégorie
        </Button>
      </div>

      {(creating || editingId) && (
        <div className={panelForm}>
          <label className="block space-y-1.5">
            <span className={fieldLabel}>Nom</span>
            <input
              value={form.name}
              onChange={e => setForm({ ...form, name: e.target.value })}
              placeholder="Ex. Kafka"
              className={fieldInputSmall}
            />
            <span className={`text-xs ${nameTooLong ? 'text-danger' : 'text-ink-muted'}`}>
              {form.name.length}/{MAX_NAME_LENGTH}
            </span>
            {nameTooLong && (
              <span className="text-xs text-danger">
                Le nom ne peut pas dépasser {MAX_NAME_LENGTH} caractères.
              </span>
            )}
          </label>
          <label className="block space-y-1.5">
            <span className={fieldLabel}>Description</span>
            <textarea
              value={form.description}
              onChange={e => setForm({ ...form, description: e.target.value })}
              rows={2}
              className={fieldInputSmall}
            />
            <span className={`text-xs ${descriptionTooLong ? 'text-danger' : 'text-ink-muted'}`}>
              {form.description.length}/{MAX_DESCRIPTION_LENGTH}
            </span>
            {descriptionTooLong && (
              <span className="text-xs text-danger">
                La description ne peut pas dépasser {MAX_DESCRIPTION_LENGTH} caractères.
              </span>
            )}
          </label>
          <div className="space-y-1.5">
            <span className={fieldLabel}>Profils rattachés</span>
            <p className="text-xs text-ink-muted">
              Aucun profil coché = catégorie disponible uniquement dans le catalogue global.
            </p>
            <div className="flex flex-wrap gap-2">
              {profiles.map(profile => {
                const selected = form.profileIds.includes(profile.id);
                return (
                  <button
                    key={profile.id}
                    type="button"
                    onClick={() => toggleProfile(profile.id)}
                    className={`px-3 py-2 rounded-xl border text-sm transition cursor-pointer focus-visible:ring-2 focus-visible:ring-navy-900 focus-visible:ring-offset-2 focus-visible:ring-offset-white dark:focus-visible:ring-offset-canvas ${
                      selected
                        ? 'bg-navy-100 border-navy-900 text-navy-900 font-semibold'
                        : 'bg-surface border-border text-ink-secondary hover:bg-canvas-subtle'
                    }`}
                  >
                    {profile.name}
                  </button>
                );
              })}
            </div>
          </div>
          {error && <p className="text-sm text-danger">{error}</p>}
          <div className="flex justify-end gap-3">
            <Button variant="secondary" size="sm" onClick={closeForm} disabled={saving}>
              Annuler
            </Button>
            <Button
              variant="primary"
              size="sm"
              onClick={handleSave}
              disabled={saving || !form.name.trim() || nameTooLong || descriptionTooLong}
            >
              {saving ? 'Sauvegarde...' : editingId ? 'Enregistrer' : 'Créer'}
            </Button>
          </div>
        </div>
      )}

      {loading ? (
        <SkeletonLines label="Chargement des catégories…" rows={4} className="p-6" />
      ) : categories.length === 0 ? (
        <div className={emptyState}>Aucune catégorie pour le moment.</div>
      ) : (
        <div className="divide-y divide-border-subtle">
          {visibleCategories.map(category => (
            <div key={category.id} className="px-6 py-4 flex items-start justify-between gap-4">
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-ink break-words">{category.name}</span>
                  <Badge variant="default">{category.challengeCount} question(s)</Badge>
                  <Badge variant="default">{category.placementCount} position(s)</Badge>
                </div>
                {category.description && (
                  <p className="text-xs text-ink-secondary mt-1 break-words">{category.description}</p>
                )}
                <p className="text-xs text-ink-muted mt-1 break-words">
                  Profils : {profileNames(category) || 'aucun'}
                </p>
              </div>
              <div className="flex gap-2">
                <IconButton onClick={() => openEdit(category)} title="Modifier">
                  <Edit2 className="w-4 h-4" />
                </IconButton>
                <IconButton onClick={() => handleDelete(category)} title="Supprimer">
                  <Trash2 className="w-4 h-4" />
                </IconButton>
              </div>
            </div>
          ))}
        </div>
      )}

      {pageCount > 1 && (
        <div className="flex flex-wrap items-center justify-between gap-3 border-t-2 border-border px-4 py-4 text-xs text-ink-secondary sm:px-6">
          <span>
            {currentPage * PAGE_SIZE + 1}–{Math.min((currentPage + 1) * PAGE_SIZE, categories.length)} sur {categories.length}
          </span>
          <Pagination page={currentPage} pageCount={pageCount} onPageChange={setPage} />
        </div>
      )}
    </div>
  );
};
