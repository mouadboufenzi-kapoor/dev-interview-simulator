import { useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { ChevronRight, X } from 'lucide-react';
import type { Profile } from '../api/profileApi';
import type { ActiveProfile } from '../api/activeProfile';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { Badge } from './common/Badge';

interface Props {
  profiles: Profile[];
  activeProfile: ActiveProfile;
  onStart: (profile: ActiveProfile) => void | Promise<void>;
}

interface DialogProps {
  profiles: Profile[];
  onSelect: (profile: Profile) => void;
  onClose: () => void;
}

const ProfileChoiceDialog = ({ profiles, onSelect, onClose }: DialogProps) => {
  const panelRef = useRef<HTMLDivElement | null>(null);
  useFocusTrap(panelRef, true, onClose);

  // Portail vers body : même raison que le widget d'assistant (ancêtre animé).
  return createPortal(
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4"
      onClick={onClose}
    >
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="profile-choice-title"
        tabIndex={-1}
        onClick={(event) => event.stopPropagation()}
        className="w-full max-w-md rounded-[6px] border-2 border-border bg-card p-5 shadow-modal"
      >
        <div className="flex items-start justify-between gap-3">
          <h2 id="profile-choice-title" className="text-[22px] font-bold text-text">
            Choisis ton profil
          </h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Fermer le choix du profil"
            className="flex h-11 w-11 shrink-0 items-center justify-center rounded border-2 border-border bg-card text-text"
          >
            <X size={18} strokeWidth={2.5} aria-hidden="true" />
          </button>
        </div>
        <p className="mt-1 text-[13px] text-muted">
          Chaque profil a ses propres questions et son propre test de niveau.
        </p>
        <ul className="mt-4 flex flex-col gap-3">
          {profiles.map((profile) =>
            profile.available ? (
              <li key={profile.code}>
                <button
                  type="button"
                  onClick={() => onSelect(profile)}
                  className="flex min-h-11 w-full items-center justify-between gap-3 rounded-[6px] border-2 border-border bg-card p-3 text-left"
                >
                  <span className="min-w-0">
                    <span className="block text-[16px] font-bold text-text">{profile.name}</span>
                    <span className="mt-0.5 block text-[13px] leading-[1.4] text-muted">
                      {profile.description}
                    </span>
                  </span>
                  <ChevronRight size={18} strokeWidth={2.5} className="shrink-0 text-accent" aria-hidden="true" />
                </button>
              </li>
            ) : (
              <li
                key={profile.code}
                className="flex items-center justify-between gap-3 rounded-[6px] border-2 border-border bg-card p-3 opacity-60"
              >
                <span className="min-w-0">
                  <span className="block text-[16px] font-bold text-text">{profile.name}</span>
                  <span className="mt-0.5 block text-[13px] leading-[1.4] text-muted">
                    {profile.description}
                  </span>
                </span>
                <Badge variant="default" size="sm">
                  Bientôt
                </Badge>
              </li>
            )
          )}
        </ul>
      </div>
    </div>,
    document.body
  );
};

export const LandingCtaSection = ({ profiles, activeProfile, onStart }: Props) => {
  const [choosing, setChoosing] = useState(false);
  const availableProfiles = profiles.filter((profile) => profile.available);

  const handleClick = () => {
    if (availableProfiles.length > 1) {
      setChoosing(true);
      return;
    }
    onStart(availableProfiles[0] ?? activeProfile);
  };

  const handleSelect = (profile: Profile) => {
    setChoosing(false);
    onStart(profile);
  };

  return (
    <section
      id="tester-mon-niveau"
      aria-labelledby="landing-cta-title"
      className="scroll-mt-20 block pb-10 md:pb-14"
    >
      <div className="flex flex-col items-stretch gap-5 rounded-[6px] bg-brand p-6 text-card shadow-[6px_6px_0_var(--color-accent)] md:flex-row md:items-center md:justify-between md:gap-8 md:p-9">
        <div>
          <h2
            id="landing-cta-title"
            className="text-[24px] font-bold leading-tight text-card md:text-[28px]"
          >
            Prêt à tester ton niveau ?
          </h2>
          <p className="mt-2 text-[15px] leading-[1.5] text-card opacity-85">
            6 questions, 4 minutes, sans inscription.
          </p>
        </div>
        <button
          type="button"
          onClick={handleClick}
          aria-haspopup={availableProfiles.length > 1 ? 'dialog' : undefined}
          className="flex h-[52px] w-full items-center justify-between gap-4 rounded border-2 border-border bg-accent px-6 text-[18px] font-bold text-card shadow-[3px_3px_0_var(--color-border)] md:h-[60px] md:min-w-[260px] md:w-auto md:shrink-0"
        >
          Tester mon niveau
          <svg
            width="22"
            height="22"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2.5}
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="M5 12h14M13 6l6 6-6 6" />
          </svg>
        </button>
      </div>
      {choosing && (
        <ProfileChoiceDialog
          profiles={profiles}
          onSelect={handleSelect}
          onClose={() => setChoosing(false)}
        />
      )}
    </section>
  );
};
