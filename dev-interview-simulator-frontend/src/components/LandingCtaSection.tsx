import { isTopLevelProfile, type Profile } from '../api/profileApi';
import type { ActiveProfile } from '../api/activeProfile';
import { LaboboAvatar } from './LaboboAvatar';

interface Props {
  profiles: Profile[];
  activeProfile: ActiveProfile;
  onStart: (profile: ActiveProfile) => void | Promise<void>;
  onOpenProfilePicker: () => void;
  loading?: boolean;
}

export const LandingCtaSection = ({
  profiles,
  activeProfile,
  onStart,
  onOpenProfilePicker,
  loading = false,
}: Props) => {
  const availableProfiles = profiles.filter((profile) => profile.available && isTopLevelProfile(profile));

  const handleClick = () => {
    if (loading) return;
    // Plusieurs profils : on ouvre la page de choix (pleine page, lisible sur
    // mobile) plutôt qu'une modale qui déborde sur petit écran.
    if (availableProfiles.length > 1) {
      onOpenProfilePicker();
      return;
    }
    onStart(availableProfiles[0] ?? activeProfile);
  };

  return (
    <section
      id="tester-mon-niveau"
      aria-labelledby="landing-cta-title"
      className="scroll-mt-20 block pb-10 md:pb-14"
    >
      <div className="flex flex-col items-stretch gap-5 rounded-[6px] bg-brand p-6 text-card shadow-[6px_6px_0_var(--color-accent)] md:flex-row md:items-center md:justify-between md:gap-8 md:p-9">
        <div className="flex flex-col items-center gap-3 text-center md:flex-row md:gap-6 md:text-left">
          <LaboboAvatar size={64} className="shrink-0" />
          <div>
            <h2
              id="landing-cta-title"
              className="text-[20px] font-bold leading-tight text-card md:text-[24px]"
            >
              Prêt à passer devant Labobo&nbsp;?
            </h2>
            <p className="mt-2 text-[13px] leading-[1.5] text-card opacity-85 md:text-[14px]">
              6 questions, sans inscription. Labobo te dit la vérité à la fin.
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={handleClick}
          disabled={loading}
          className="flex h-[52px] w-full items-center justify-between gap-4 rounded border-2 border-border bg-accent px-6 text-[16px] font-bold text-card shadow-[3px_3px_0_var(--color-border)] disabled:cursor-progress disabled:opacity-60 md:h-[60px] md:min-w-[260px] md:w-auto md:shrink-0"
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
    </section>
  );
};
