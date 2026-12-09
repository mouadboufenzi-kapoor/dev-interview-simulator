import { ArrowRight } from 'lucide-react';
import type { Profile } from '../api/profileApi';
import { BackButton } from './common/BackButton';

export type ProfilePickerMode = 'placement' | 'add-profile';

interface Props {
  profiles: Profile[];
  mode?: ProfilePickerMode;
  loading?: boolean;
  onStart: (profile: Profile) => void | Promise<void>;
  onBack: () => void;
}

const COPY: Record<ProfilePickerMode, { title: string; caption: string; action: string }> = {
  placement: {
    title: 'Choisis ton profil',
    caption: 'Chaque profil a son propre test : 6 questions pour situer ton niveau.',
    action: 'Tester mon niveau',
  },
  'add-profile': {
    title: 'Choisis un nouveau profil',
    caption: 'Teste un nouveau profil : ton niveau actuel est conservé.',
    action: 'Configurer',
  },
};

const CARD_BASE =
  'group flex h-full w-full flex-col rounded-[6px] border-2 border-border bg-card p-5 text-left transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand focus-visible:ring-offset-2';

const CardContent = ({ profile, action }: { profile: Profile; action: string }) => (
  <>
    <span className="block text-center font-reading text-[22px] font-semibold leading-[1.15] tracking-[-0.03em] text-text md:text-[26px]">
      {profile.name}
    </span>
    <span
      className={`mt-auto flex items-center justify-end gap-1.5 pt-6 font-mono text-[11px] font-bold uppercase tracking-[0.08em] ${
        profile.available ? 'text-accent-text' : 'text-muted'
      }`}
    >
      {profile.available ? action : 'Bientôt'}
      {profile.available && (
        <ArrowRight
          size={14}
          strokeWidth={2.5}
          aria-hidden="true"
          className="shrink-0 transition-transform group-hover:translate-x-0.5"
        />
      )}
    </span>
  </>
);

export const PlacementProfilesPage = ({
  profiles,
  mode = 'placement',
  loading = false,
  onStart,
  onBack,
}: Props) => {
  const copy = COPY[mode];
  const availableCount = profiles.filter((profile) => profile.available).length;

  return (
    <div className="w-full">
      {/* Retour à gauche, titre centré sur la même ligne. */}
      <div className="relative flex min-h-11 items-center justify-center">
        <div className="absolute left-0 top-1/2 -translate-y-1/2">
          <BackButton onClick={onBack} />
        </div>
        <h1 className="max-w-[calc(100%-4rem)] text-center font-serif text-[clamp(24px,6vw,38px)] font-bold leading-[1.15] tracking-[-0.02em] text-brand dark:text-text">
          {copy.title}
        </h1>
      </div>

      <p className="mx-auto mt-3 max-w-[520px] text-center text-[14px] leading-[1.5] text-muted md:text-[15px]">
        {copy.caption}
      </p>

      {profiles.length === 0 ? (
        <p className="mx-auto mt-8 max-w-[640px] rounded-[6px] border-2 border-border bg-card p-5 text-center text-[15px] text-muted">
          Les profils ne sont pas disponibles pour le moment.
        </p>
      ) : (
        <ul className="mx-auto mb-12 mt-10 grid max-w-[880px] grid-cols-1 gap-4 sm:grid-cols-2 md:mb-28 md:mt-12 lg:grid-cols-3">
          {profiles.map((profile) => (
            <li key={profile.code} className="min-w-0">
              {profile.available ? (
                <button
                  type="button"
                  disabled={loading}
                  onClick={() => onStart(profile)}
                  className={`${CARD_BASE} shadow-[4px_4px_0_var(--color-accent)] hover:-translate-y-px hover:shadow-[6px_6px_0_var(--color-accent)] disabled:cursor-progress disabled:opacity-60`}
                >
                  <CardContent profile={profile} action={copy.action} />
                </button>
              ) : (
                <div aria-disabled="true" className={`${CARD_BASE} border-dashed bg-card/60 opacity-70`}>
                  <CardContent profile={profile} action={copy.action} />
                </div>
              )}
            </li>
          ))}
        </ul>
      )}

      {profiles.length > 0 && availableCount === 0 && (
        <p className="mx-auto mt-4 max-w-[880px] text-center text-[14px] text-muted">
          Aucun test n'est ouvert pour le moment, reviens bientôt.
        </p>
      )}
    </div>
  );
};
