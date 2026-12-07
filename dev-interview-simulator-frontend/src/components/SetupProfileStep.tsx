import { useCallback } from 'react';
import { StatTiles, type StatItem } from './common/StatTiles';
import { ProgramSection } from './ProgramSection';
import { ProfileCarousel } from './ProfileCarousel';
import { HowItWorksSection } from './HowItWorksSection';
import { TestimonialsSection } from './TestimonialsSection';
import { FaqSection } from './FaqSection';
import { LandingCtaSection } from './LandingCtaSection';
import { AssistantWidget } from './AssistantWidget';
import type { Profile } from '../api/profileApi';
import { FALLBACK_PROFILE, type ActiveProfile } from '../api/activeProfile';

export const COMMERCIAL_STATS: readonly StatItem[] = [
  { value: 9000, suffix: '+', label: 'Questions' },
  { value: 100, suffix: '+', label: 'Utilisateurs' },
  { value: 4, label: 'Challenges' },
];

interface Props {
  profiles: Profile[];
  activeProfileCode?: string;
  onSelectProfile: (profile: ActiveProfile) => boolean | Promise<boolean>;
  onPlacement: (profile: ActiveProfile) => void;
  onPersonalize: () => void;
  onLogin: () => void;
  isGuest: boolean;
}

export const SetupProfileStep = ({
  profiles,
  activeProfileCode,
  onSelectProfile,
  onPlacement,
  onPersonalize,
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

  const handleStartPlacement = useCallback(async (profile: ActiveProfile) => {
    const selected = await onSelectProfile(profile);
    if (!selected) return;
    onPlacement(profile);
  }, [onPlacement, onSelectProfile]);

  return (
  <div className="screen-transition relative w-full flex flex-col items-center pt-4 pb-4 sm:pt-10 sm:pb-6 px-4 md:px-6 md:pt-14 md:pb-0">
    <div className="w-full max-w-4xl mx-auto space-y-10 sm:space-y-12 text-center md:max-w-[1120px] md:space-y-0 md:text-left">
      <div className="md:grid md:grid-cols-2 md:items-center md:gap-14">
        <div className="space-y-6 md:min-w-0 md:max-w-full">
          <h1 className="mx-auto font-serif font-bold text-brand text-center leading-[1.12] tracking-[-0.02em] text-[clamp(24px,8vw,58px)] [text-wrap:balance] mb-[0.95em] md:mb-0 md:text-left md:text-[clamp(32px,3.4vw,44px)] md:leading-[1.2]">
            Réussissez vos <span className="hero-hl md:text-[clamp(28px,3.2vw,40px)]">entretiens techniques.</span>
          </h1>
          <p className="text-sm sm:text-base text-muted font-reading max-w-lg mx-auto leading-relaxed max-sm:-mt-2 md:mx-0 md:mt-[26px] md:max-w-[520px] md:text-[17px] md:leading-[1.6]">
            Développeur, cloud, cybersécurité, data… Quel que soit ton profil IT, entraîne-toi sur de vraies situations d'entretien et découvre ton niveau en <b>4 minutes</b>.
          </p>
          <StatTiles items={[...COMMERCIAL_STATS]} className="my-6 sm:my-6 md:mt-[30px] md:max-w-[520px]" />
        </div>
        <div className="max-sm:mt-8">
        <ProfileCarousel
          key={`${profiles.length}-${activeProfileCode ?? 'none'}`}
          profiles={profiles}
          activeProfileCode={activeProfileCode}
          onSelectProfile={onSelectProfile}
          onPlacement={onPlacement}
          onPersonalize={onPersonalize}
        />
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
      <HowItWorksSection />
      <TestimonialsSection />
      <FaqSection />
      <LandingCtaSection
        profiles={profiles}
        activeProfile={activeProfile}
        onStart={handleStartPlacement}
      />
      <AssistantWidget />
    </div>
  </div>
  );
};
