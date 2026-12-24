import { useLayoutEffect, useRef, useState } from 'react';
import type { CSSProperties, RefObject } from 'react';
import { createPortal } from 'react-dom';
import { Plus, X } from 'lucide-react';
import type { DifficultyLevel } from '../types';
import type { ProfileLevel } from '../api/profileApi';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { backdropAnimation, panelAnimation, usePresence } from '../hooks/usePresence';
import { Button } from './common/Button';
import { SkeletonLines } from './common/Skeleton';

const LEVEL_LABELS: Record<DifficultyLevel, string> = {
  JUNIOR: 'Junior',
  INTERMEDIATE: 'Confirmé',
  ADVANCED: 'Senior',
};

interface Props {
  open: boolean;
  anchorRef?: RefObject<HTMLButtonElement | null>;
  profiles: ProfileLevel[];
  activeProfileId?: number;
  loading: boolean;
  error: string | null;
  switchingId: number | null;
  onClose: () => void;
  onSelect: (profile: ProfileLevel) => void;
  onAddProfile: () => void;
}

export const ProfileSwitcher = ({
  open,
  anchorRef,
  profiles,
  activeProfileId,
  loading,
  error,
  switchingId,
  onClose,
  onSelect,
  onAddProfile,
}: Props) => {
  const panelRef = useRef<HTMLDivElement | null>(null);
  const [panelStyle, setPanelStyle] = useState<CSSProperties>({});
  useFocusTrap(panelRef, open, onClose);
  const { mounted, leaving } = usePresence(open);

  useLayoutEffect(() => {
    if (!open) return;
    const updatePosition = () => {
      const rect = anchorRef?.current?.getBoundingClientRect();
      if (!rect) return;
      const width = Math.min(320, window.innerWidth - 32);
      setPanelStyle({
        position: 'fixed',
        top: rect.bottom + 8,
        left: Math.min(Math.max(16, rect.right - width), window.innerWidth - width - 16),
        width,
        maxHeight: Math.min(window.innerHeight * 0.7, window.innerHeight - rect.bottom - 24),
      });
    };
    updatePosition();
    window.addEventListener('resize', updatePosition);
    return () => window.removeEventListener('resize', updatePosition);
  }, [open, anchorRef]);

  if (!mounted) return null;

  const content = (
    <>
      <div className="flex items-start justify-between gap-3">
        <h2 id="profile-switcher-title" className="font-serif text-base font-bold text-ink">
          Changer de profil
        </h2>
        <button
          type="button"
          onClick={onClose}
          aria-label="Fermer"
          className="rounded-lg p-1.5 text-ink-muted transition hover:bg-selected hover:text-ink"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      {error && <p className="mt-3 text-sm text-danger">{error}</p>}

      <div className="mt-3 space-y-2">
        {loading && <SkeletonLines label="Chargement des profils…" rows={3} rowClassName="h-12 w-full rounded-xl" />}
        {!loading && profiles.length === 0 && !error && (
          <p className="text-sm text-ink-muted">Aucun profil pour le moment.</p>
        )}
        {!loading && profiles.map((profile) => {
          const isActive = profile.profileId === activeProfileId;
          const busy = switchingId !== null;
          return (
            <button
              key={profile.profileId}
              type="button"
              disabled={busy}
              onClick={() => onSelect(profile)}
              aria-current={isActive ? 'true' : undefined}
              className={`flex w-full items-center justify-between gap-3 rounded-lg border-2 px-3 py-2.5 text-left transition disabled:cursor-not-allowed disabled:opacity-60 ${isActive ? 'border-success bg-selected' : 'border-border bg-card hover:bg-selected'}`}
            >
              <span className="flex min-w-0 items-center gap-2">
                <span className="truncate text-sm font-semibold text-ink">{profile.name}</span>
                {isActive && (
                  <span
                    role="img"
                    aria-label="Profil actif"
                    title="Profil actif"
                    className="h-3 w-3 shrink-0 rounded-full bg-success shadow-[0_0_0_2px_var(--color-bg)]"
                  />
                )}
              </span>
              <span className={`shrink-0 rounded border-2 border-border px-2 py-0.5 font-mono text-[10px] font-bold uppercase tracking-[0.04em] shadow-[2px_2px_0_#ff5a2f] ${isActive ? 'bg-brand text-white' : 'bg-bg text-ink'}`}>
                {LEVEL_LABELS[profile.level]}
              </span>
            </button>
          );
        })}
      </div>

      <Button
        type="button"
        variant="primary"
        fullWidth
        onClick={onAddProfile}
        leftIcon={<Plus className="h-4 w-4" />}
        className="mt-3"
      >
        Ajouter un profil
      </Button>
    </>
  );

  return createPortal(
    <>
      <div
        className={`fixed inset-0 z-40 bg-black/40 ${backdropAnimation(leaving)}`}
        onClick={onClose}
        aria-hidden="true"
      />
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="profile-switcher-title"
        tabIndex={-1}
        style={panelStyle}
        className={`z-50 overflow-y-auto rounded-xl border-2 border-border bg-surface p-4 shadow-2xl ${panelAnimation(leaving)}`}
      >
        {content}
      </div>
    </>,
    document.body
  );
};
