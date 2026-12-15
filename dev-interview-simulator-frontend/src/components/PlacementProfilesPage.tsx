import {
  ArrowRight,
  Bot,
  ChevronRight,
  ClipboardList,
  Cloud,
  Database,
  ShieldCheck,
} from 'lucide-react';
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

// Valeurs déjà utilisées par la landing et le carrousel des profils.
const PLACEMENT_TEST = { questionCount: 6, durationMinutes: 4 } as const;

const COPY: Record<
  ProfilePickerMode,
  { title: string; caption: string; mobileCaption: string; action: string }
> = {
  placement: {
    title: 'Choisis ton profil',
    caption: `Chaque profil a son propre test : ${PLACEMENT_TEST.questionCount} questions pour situer ton niveau.`,
    mobileCaption: `Chaque profil a son propre test : ${PLACEMENT_TEST.questionCount} questions, ${PLACEMENT_TEST.durationMinutes} minutes, pour situer ton niveau.`,
    action: 'Tester mon niveau',
  },
  'add-profile': {
    title: 'Choisis un nouveau profil',
    caption: 'Teste un nouveau profil : ton niveau actuel est conservé.',
    mobileCaption: 'Teste un nouveau profil : ton niveau actuel est conservé.',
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
    className="flex h-[46px] w-[46px] shrink-0 items-center justify-center rounded-[6px] border-2 border-[#0a2342] bg-[#eaeef5] text-[#0a2342]"
  >
    {getProfileIcon(code)}
  </span>
);

const ProfileInfoLine = () => (
  <span className="flex items-center gap-5 text-[13px] font-bold text-text">
    <span className="flex items-center gap-1.5">
      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="shrink-0 text-accent">
        <path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01" />
      </svg>
      <span>{PLACEMENT_TEST.questionCount} questions</span>
    </span>
    <span className="flex items-center gap-1.5">
      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="shrink-0 text-accent">
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7v5l3 2" />
      </svg>
      <span>{PLACEMENT_TEST.durationMinutes} minutes</span>
    </span>
  </span>
);

const CARD_BASE =
  'group flex h-full w-full flex-col rounded-[6px] border-2 border-border bg-card p-5 text-left transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand focus-visible:ring-offset-2';

const ROW_BASE =
  'group flex h-full min-h-[76px] w-full items-center rounded-[6px] border-2 border-border bg-card px-3.5 py-3 text-left transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand focus-visible:ring-offset-2 active:translate-y-px active:shadow-none disabled:cursor-progress disabled:opacity-60 md:min-h-0 md:flex-col md:items-stretch md:p-5 md:duration-[120ms] md:active:translate-y-0';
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
    <div className="mx-auto w-full md:max-w-[1100px] md:px-6">
      {/* Mobile : retour et titre à gauche. Ordinateur : retour à gauche, titre centré. */}
      <div className="relative flex min-h-11 items-center justify-start gap-2 md:justify-center md:gap-0">
        <div className="md:absolute md:left-0 md:top-1/2 md:-translate-y-1/2">
          <BackButton onClick={onBack} touchTargetMobile />
        </div>
        <h1 className="min-w-0 flex-1 text-left font-serif text-[28px] font-bold leading-[1.15] tracking-[-0.02em] text-brand dark:text-text md:max-w-[calc(100%-4rem)] md:flex-none md:text-center md:text-[44px] md:leading-[1.1]">
          {copy.title}
        </h1>
      </div>

      <p className="mt-1.5 max-w-none text-left text-[14px] leading-[1.5] text-muted md:mx-auto md:mt-2 md:max-w-[720px] md:text-center md:text-[17px] md:leading-[1.45]">
        <span className="md:hidden">{copy.mobileCaption}</span>
        <span className="hidden md:inline">{copy.caption}</span>
      </p>

      {profiles.length === 0 ? (
        <p className="mx-auto mt-8 max-w-[640px] rounded-[6px] border-2 border-border bg-card p-5 text-center text-[15px] text-muted">
          Les profils ne sont pas disponibles pour le moment.
        </p>
      ) : (
        <ul className="mx-auto mb-12 mt-5 grid grid-cols-1 gap-3.5 md:mb-28 md:mt-10 md:max-w-none md:grid-cols-3 md:gap-6">
          {profiles.map((profile) => (
            <li key={profile.code} className="min-w-0">
              {profile.available ? (
                <button
                  type="button"
                  disabled={loading}
                  onClick={() => onStart(profile)}
                  aria-label={`${profile.name}, ${copy.action.toLowerCase()}`}
                  className={`${ROW_BASE} shadow-[3px_3px_0_var(--color-border)] md:shadow-[4px_4px_0_var(--color-border)] md:hover:translate-y-0 md:hover:shadow-[4px_4px_0_var(--color-accent)] md:focus-visible:shadow-[4px_4px_0_var(--color-accent)] md:active:shadow-[4px_4px_0_var(--color-border)]`}
                >
                  <span className="flex w-full items-center gap-3 md:hidden">
                    <ProfileIconBox code={profile.code} />
                    <span className="min-w-0 flex-1">
                      <span className="block font-serif text-[17px] font-bold leading-[1.15] tracking-[-0.02em] text-text">
                        {profile.name}
                      </span>
                      <span className="mt-1 line-clamp-2 block text-[13px] leading-[1.35] text-muted">
                        {profile.description}
                      </span>
                    </span>
                    <ChevronRight size={22} strokeWidth={2} aria-hidden="true" className="shrink-0 text-text" />
                  </span>
                  <span className="hidden flex-1 flex-col gap-3 md:flex">
                    <span className="flex w-full items-center justify-between gap-3">
                      <ProfileIconBox code={profile.code} />
                      <span className="inline-flex shrink-0 items-center rounded border-2 border-[#0a2342] bg-[#d6e0f0] px-1.5 py-[3px] font-mono text-[11px] font-medium uppercase leading-none tracking-[0.06em] text-[#0a2342]">
                        Disponible
                      </span>
                    </span>
                    <span className="block font-serif text-[22px] font-bold leading-[1.15] tracking-[-0.02em] text-text">
                      {profile.name}
                    </span>
                    <span className="block text-[13px] leading-[1.35] text-muted">
                      {profile.description}
                    </span>
                    <ProfileInfoLine />
                    <span className="mt-auto flex h-[46px] w-full items-center justify-between rounded border-2 border-border bg-card px-4 text-[15px] font-bold text-text">
                      <span>{copy.action}</span>
                      <ArrowRight size={20} strokeWidth={2.5} aria-hidden="true" className="shrink-0" />
                    </span>
                  </span>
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
