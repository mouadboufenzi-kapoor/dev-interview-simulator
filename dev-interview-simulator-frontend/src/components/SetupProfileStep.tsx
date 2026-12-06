import { StatTiles, type StatItem } from './common/StatTiles';
import { ProgramSection } from './ProgramSection';
import { ProfileCarousel } from './ProfileCarousel';
import type { Profile } from '../api/profileApi';
import type { ActiveProfile } from '../api/activeProfile';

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
  return (
  <div className="screen-transition relative w-full flex flex-col items-center pt-4 pb-4 sm:pt-10 sm:pb-6 px-4 md:px-6 md:pt-14 md:pb-0">
    <div className="w-full max-w-4xl mx-auto space-y-10 sm:space-y-12 text-center md:max-w-[1120px] md:space-y-0 md:text-left">
      <div className="md:grid md:grid-cols-2 md:items-center md:gap-14">
        <div className="space-y-6">
          <h1 className="mx-auto font-serif font-bold text-brand text-center leading-[1.12] tracking-[-0.02em] text-[clamp(24px,8vw,58px)] [text-wrap:balance] mb-[0.95em] md:mb-0 md:text-left md:text-[clamp(36px,5vw,56px)]">
            Réussissez vos <span className="hero-hl md:text-[clamp(30px,4.4vw,50px)]">entretiens techniques.</span>
          </h1>
          <p className="text-sm sm:text-base text-muted font-sans max-w-lg mx-auto leading-relaxed max-sm:-mt-2 md:mx-0 md:mt-[26px] md:max-w-[520px] md:text-[19px] md:leading-[1.55]">
            Des exercices inspirés de situations réelles : en <b>Java</b>, <b>Spring Boot</b>, <b>Full Stack</b>, <b>Base de données</b>, <b>DevOps</b> et bien plus.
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
    </div>
  </div>
  );
};
