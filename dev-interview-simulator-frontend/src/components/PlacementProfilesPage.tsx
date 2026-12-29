import {
  ArrowRight,
  Bot,
  ChevronRight,
  ClipboardList,
  Cloud,
  Database,
  ShieldCheck,
} from 'lucide-react';
import { isTopLevelProfile, type Profile } from '../api/profileApi';
import { useChooseProfile } from '../hooks/useChooseProfile';
import { BackButton } from './common/BackButton';
import { LaboboAvatar } from './LaboboAvatar';

export type ProfilePickerMode = 'placement' | 'add-profile';

interface Props {
  profiles: Profile[];
  mode?: ProfilePickerMode;
  loading?: boolean;
  onStart: (profile: Profile) => void | Promise<void>;
  onBack: () => void;
}

// Valeurs déjà utilisées par la landing et le carrousel des profils.
const PLACEMENT_TEST = { questionCount: 6, durationMinutes: 4 } as const;

const COPY: Record<
  ProfilePickerMode,
  { title: string; caption: string; action: string }
> = {
  placement: {
    title: 'Quel poste tu vises ?',
    caption: 'Choisis ton terrain. Labobo te dit ensuite où tu en es vraiment.',
    action: 'Tester mon niveau',
  },
  'add-profile': {
    title: 'Choisis un nouveau profil',
    caption: 'Teste un nouveau profil : ton niveau actuel est conservé.',
    action: 'Configurer',
  },
};

const DEVELOPER_ICON = (
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <rect x="3" y="7" width="18" height="13" rx="2" />
    <path d="M9 7V4h6v3" />
  </svg>
);

const GENERIC_ICON = (
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M12 3l9 5-9 5-9-5z" />
    <path d="M3 13l9 5 9-5" />
  </svg>
);

const getProfileIcon = (code: string) => {
  switch (code) {
    case 'DEVELOPER':
      return DEVELOPER_ICON;
    case 'DEVOPS_CLOUD':
      return <Cloud size={22} strokeWidth={2} aria-hidden="true" />;
    case 'CYBERSECURITY':
      return <ShieldCheck size={22} strokeWidth={2} aria-hidden="true" />;
    case 'DATA_SCIENCE':
      return <Database size={22} strokeWidth={2} aria-hidden="true" />;
    case 'IT_PROJECT_MANAGER':
      return <ClipboardList size={22} strokeWidth={2} aria-hidden="true" />;
    case 'AI_ENGINEER':
      return <Bot size={22} strokeWidth={2} aria-hidden="true" />;
    default:
      return GENERIC_ICON;
  }
};

const ProfileIconBox = ({ code }: { code: string }) => (
  <span
    aria-hidden="true"
    className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-selected text-brand dark:text-text"
  >
    {getProfileIcon(code)}
  </span>
);

const CARD_CLASS =
  'group flex h-full w-full items-center gap-3.5 rounded-2xl border border-border/15 bg-card p-4 text-left shadow-sm transition duration-200 hover:-translate-y-0.5 hover:border-accent/40 hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 active:translate-y-0 disabled:cursor-progress disabled:opacity-60 md:flex-col md:items-start md:gap-4 md:p-6';

export const PlacementProfilesPage = ({
  profiles: allProfiles,
  mode = 'placement',
  loading = false,
  onStart,
  onBack,
}: Props) => {
  const copy = COPY[mode];
  const chooseProfile = useChooseProfile();
  const profiles = allProfiles.filter(isTopLevelProfile);
  const availableCount = profiles.filter((profile) => profile.available).length;
  const handleStart = async (profile: Profile) => {
    const chosen = await chooseProfile(profile);
    if (chosen) onStart(chosen as Profile);
  };

  return (
    <div className="mx-auto w-full md:max-w-[1040px] md:px-6">
      <div className="relative flex min-h-11 items-center gap-2 md:justify-center">
        <div className="shrink-0 md:absolute md:left-0 md:top-1/2 md:-translate-y-1/2">
          <BackButton onClick={onBack} touchTargetMobile />
        </div>
        <span className="inline-flex min-w-0 items-center gap-1.5 whitespace-nowrap text-[12.5px] font-semibold text-muted md:text-[13px]">
          <LaboboAvatar size={30} />
          {mode === 'placement'
            ? `Test de niveau · ${PLACEMENT_TEST.questionCount} questions · ${PLACEMENT_TEST.durationMinutes} min`
            : 'Nouveau profil'}
        </span>
      </div>

      <div className="mt-2 flex flex-col items-start md:items-center md:text-center">
        <h1 className="mt-1 font-serif text-[28px] font-bold leading-[1.1] tracking-[-0.03em] text-text md:text-[42px]">
          {copy.title}
        </h1>
        <p className="mt-2 max-w-[560px] text-[14px] leading-[1.5] text-muted md:text-[16px]">{copy.caption}</p>
      </div>

      {profiles.length === 0 ? (
        <p className="mx-auto mt-8 max-w-[640px] rounded-2xl border border-border/15 bg-card p-5 text-center text-[15px] text-muted">
          Les profils ne sont pas disponibles pour le moment.
        </p>
      ) : (
        <ul className="mb-12 mt-6 grid grid-cols-1 gap-3 sm:grid-cols-2 md:mb-24 md:mt-10 md:grid-cols-3 md:gap-5">
          {profiles.map((profile) => (
            <li key={profile.code} className="min-w-0">
              {profile.available ? (
                <button
                  type="button"
                  disabled={loading}
                  onClick={() => void handleStart(profile)}
                  aria-label={`${profile.name}, ${copy.action.toLowerCase()}`}
                  className={CARD_CLASS}
                >
                  <ProfileIconBox code={profile.code} />
                  <span className="min-w-0 flex-1">
                    <span className="block text-[16px] font-semibold leading-tight text-text md:text-[19px]">
                      {profile.name}
                    </span>
                    <span className="mt-1 line-clamp-1 block text-[13px] leading-[1.4] text-muted md:line-clamp-2">
                      {profile.description}
                    </span>
                  </span>
                  <ChevronRight
                    size={20}
                    strokeWidth={2}
                    aria-hidden="true"
                    className="shrink-0 text-muted transition-transform group-hover:translate-x-0.5 md:hidden"
                  />
                  <span className="hidden w-full items-center justify-between pt-1 md:flex">
                    <span className="text-[13px] font-medium text-muted">{copy.action}</span>
                    <span className="flex h-8 w-8 items-center justify-center rounded-full bg-selected text-text transition-colors group-hover:bg-accent group-hover:text-card">
                      <ArrowRight size={16} strokeWidth={2.5} aria-hidden="true" />
                    </span>
                  </span>
                </button>
              ) : (
                <div
                  aria-disabled="true"
                  className="flex h-full w-full items-center gap-3.5 rounded-2xl border border-dashed border-border/25 bg-card/60 p-4 opacity-70 md:flex-col md:items-start md:p-6"
                >
                  <ProfileIconBox code={profile.code} />
                  <span className="min-w-0 flex-1">
                    <span className="block text-[16px] font-semibold leading-tight text-text md:text-[19px]">
                      {profile.name}
                    </span>
                    <span className="mt-1 block text-[12px] font-medium text-muted">Bientôt</span>
                  </span>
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
