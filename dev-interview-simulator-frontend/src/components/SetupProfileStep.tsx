import { useCallback } from 'react';
import { useChooseProfile } from '../hooks/useChooseProfile';
import { StatTiles, type StatItem } from './common/StatTiles';
import { ProgramSection } from './ProgramSection';
import { ProfileCarousel } from './ProfileCarousel';
import { HowItWorksSection } from './HowItWorksSection';
import { LaboboRecruiterSection } from './LaboboRecruiterSection';
import { TestimonialsSection } from './TestimonialsSection';
import { FaqSection } from './FaqSection';
import { LandingCtaSection } from './LandingCtaSection';
import type { Profile } from '../api/profileApi';
import { FALLBACK_PROFILE, type ActiveProfile } from '../api/activeProfile';

export const COMMERCIAL_STATS: readonly StatItem[] = [
  { value: 18000, suffix: '+', label: 'Questions' },
  { value: 5000, suffix: '+', label: 'Simulations' },
  { value: 100, suffix: ' %', label: 'Gratuit' },
];

interface Props {
  profiles: Profile[];
  profilesReady: boolean;
  activeProfileCode?: string;
  onSelectProfile: (profile: ActiveProfile) => boolean | Promise<boolean>;
  onPlacement: (profile: ActiveProfile) => void;
  onPersonalize: () => void;
  onOpenProfilePicker: () => void;
  onLogin: () => void;
  isGuest: boolean;
}

const SKELETON_DOT_COUNT = 6;

const ProfileCarouselSkeleton = () => (
  <div
    role="status"
    aria-live="polite"
    className="w-full md:mx-auto md:max-w-[460px]"
  >
    <span className="sr-only">Chargement des profils…</span>
    <div
      aria-hidden="true"
      className="box-border w-full rounded-none border-2 border-border bg-card p-4 shadow-[6px_6px_0_var(--color-accent)] md:p-7"
    >
      <div className="flex items-center gap-3">
        <span className="h-8 w-8 shrink-0 animate-pulse rounded-none bg-text/10 md:h-9 md:w-9" />
        <span className="h-7 w-44 max-w-[60%] animate-pulse rounded-none bg-text/10" />
      </div>
      <div className="mt-4 space-y-2">
        <span className="block h-3.5 w-full animate-pulse rounded-none bg-text/10" />
        <span className="block h-3.5 w-3/4 animate-pulse rounded-none bg-text/10" />
      </div>
      <div className="mt-4 flex items-center gap-5">
        <span className="h-4 w-24 animate-pulse rounded-none bg-text/10" />
        <span className="h-4 w-24 animate-pulse rounded-none bg-text/10" />
      </div>
      <div className="mt-5 flex flex-col gap-2.5">
        <span className="h-[52px] w-full animate-pulse rounded-none border-2 border-border bg-text/10 md:h-[60px]" />
        <span className="h-[46px] w-full animate-pulse rounded-none border-2 border-border bg-text/10 md:h-[50px]" />
      </div>
    </div>
    <div aria-hidden="true" className="mt-5 flex items-center justify-center gap-2">
      {Array.from({ length: SKELETON_DOT_COUNT }, (_, index) => (
        <span key={index} className="h-[9px] w-[9px] animate-pulse rounded-none bg-text/10" />
      ))}
    </div>
  </div>
);

export const SetupProfileStep = ({
  profiles,
  profilesReady,
  activeProfileCode,
  onSelectProfile,
  onPlacement,
  onPersonalize,
  onOpenProfilePicker,
  onLogin,
  isGuest,
}: Props) => {
  // Même chaîne d'actions que le bouton « Tester mon niveau » du carrousel :
  // on réutilise les callbacks reçus (sélection + placement), sans les recopier.
  const activeProfile: ActiveProfile =
    profiles.find((profile) => profile.code === activeProfileCode) ??
    profiles.find((profile) => profile.available) ??
    profiles[0] ??
    FALLBACK_PROFILE;

  const chooseProfile = useChooseProfile();
  const handleStartPlacement = useCallback(async (profile: ActiveProfile) => {
    const chosen = await chooseProfile(profile);
    if (!chosen) return;
    const selected = await onSelectProfile(chosen);
    if (!selected) return;
    onPlacement(chosen);
  }, [chooseProfile, onPlacement, onSelectProfile]);

  return (
  <div className="screen-transition relative w-full flex flex-col items-center pt-4 pb-4 sm:pt-10 sm:pb-6 px-4 md:px-6 md:pt-14 md:pb-0">
    <div className="w-full max-w-4xl mx-auto space-y-10 sm:space-y-12 text-center md:max-w-[1120px] md:space-y-0 md:text-left">
      <div className="md:grid md:grid-cols-2 md:items-center md:gap-14">
        <div className="space-y-6 md:min-w-0 md:max-w-full">
          <h1 className="mx-auto font-serif font-bold text-brand text-center leading-[1.12] tracking-[-0.02em] text-[clamp(24px,8vw,58px)] [text-wrap:balance] mb-[0.95em] md:mb-0 md:text-left md:text-[clamp(32px,3.4vw,44px)] md:leading-[1.2]">
            Réussissez vos <span className="hero-hl md:text-[clamp(28px,3.2vw,40px)]">entretiens techniques.</span>
          </h1>
          <div className="mx-auto max-w-lg md:mx-0 md:mt-[26px] md:max-w-[540px]">
            <p className="mt-2.5 font-sans text-[17px] font-medium leading-[1.5] tracking-[-0.01em] text-text [text-wrap:pretty] sm:text-[18px] md:mt-3 md:text-[20px] md:leading-[1.45]">
              <span className="font-semibold text-brand dark:text-text">Du junior au senior</span>,
              entraîne-toi sur{' '}
              <span className="box-decoration-clone bg-[linear-gradient(transparent_58%,var(--color-selected)_58%)] font-bold">
                de vraies situations d'entretien
              </span>{' '}
              et découvre ton niveau en{' '}
              <span className="whitespace-nowrap font-mono text-[0.9em] font-bold text-brand dark:text-accent-text">
                4 minutes
              </span>
              .
            </p>
          </div>
          <StatTiles items={[...COMMERCIAL_STATS]} className="my-6 sm:my-6 md:mt-[30px] md:max-w-[520px]" />
        </div>
        <div className="max-sm:mt-8">
        {profilesReady ? (
        <ProfileCarousel
          key={`${profiles.length}-${activeProfileCode ?? 'none'}`}
          profiles={profiles}
          activeProfileCode={activeProfileCode}
          onSelectProfile={onSelectProfile}
          onPlacement={onPlacement}
          onPersonalize={onPersonalize}
        />
        ) : (
          <ProfileCarouselSkeleton />
        )}
        {isGuest && (
          <div className="mt-[18px] text-center text-sm text-[#52647a] dark:text-muted sm:text-base">
            Déjà un compte ?{' '}
            <button
              type="button"
              onClick={onLogin}
              className="min-h-11 text-[#0a2342] underline cursor-pointer dark:text-brand"
            >
              Se connecter
            </button>
          </div>
        )}
        </div>
      </div>
      <ProgramSection />
      <LaboboRecruiterSection />
      <HowItWorksSection />
      <TestimonialsSection />
      <FaqSection />
      <LandingCtaSection
        profiles={profiles}
        activeProfile={activeProfile}
        onStart={handleStartPlacement}
        onOpenProfilePicker={onOpenProfilePicker}
        loading={!profilesReady}
      />
    </div>
  </div>
  );
};
