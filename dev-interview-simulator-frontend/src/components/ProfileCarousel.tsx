import { useEffect, useRef, useState } from 'react';
import type { KeyboardEvent, ReactNode } from 'react';
import type { Profile } from '../api/profileApi';
import {
  DEFAULT_PROFILE_CODE,
  FALLBACK_PROFILE,
  type ActiveProfile,
} from '../api/activeProfile';
import { useHasCompletedGuestTest } from '../hooks/useHasCompletedGuestTest';

interface Props {
  profiles: Profile[];
  activeProfileCode?: string;
  onSelectProfile: (profile: ActiveProfile) => void | Promise<void>;
  onPlacement: (profile: ActiveProfile) => void;
  onPersonalize: () => void;
}

const COPY = {
  default: {
    description: 'Teste-toi et découvre ton niveau actuel.',
    placementLabel: 'Tester mon niveau',
  },
  returning: {
    description: 'Pas convaincu du résultat ? Retente ta chance.',
    placementLabel: 'Retenter le test',
  },
};

const PROFILE_ICONS: Record<string, ReactNode> = {
  DEVELOPER: (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#0a2342" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="3" y="7" width="18" height="13" rx="2" />
      <path d="M9 7V4h6v3" />
    </svg>
  ),
  DEVOPS: (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#0a2342" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="3" y="4" width="18" height="7" rx="1.5" />
      <rect x="3" y="13" width="18" height="7" rx="1.5" />
      <path d="M7 8h.01M7 17h.01" />
    </svg>
  ),
};

const GENERIC_ICON: ReactNode = (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#0a2342" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M12 3l9 5-9 5-9-5z" />
    <path d="M3 13l9 5 9-5" />
  </svg>
);

interface CardProps {
  profile: ActiveProfile;
  onPrimary: (profile: ActiveProfile) => void;
  onSecondary: (profile: ActiveProfile) => void;
}

const ProfileCard = ({ profile, onPrimary, onSecondary }: CardProps) => {
  const hasCompletedTest = useHasCompletedGuestTest(profile.code);
  const isDeveloper = profile.code === DEFAULT_PROFILE_CODE;
  const copy = COPY[hasCompletedTest ? 'returning' : 'default'];
  const description = isDeveloper ? copy.description : profile.description;
  const badge = profile.available ? 'Disponible' : profile.announced ? 'Bientôt' : null;

  return (
    <section className="box-border w-full max-w-full rounded-[6px] border-2 border-[#0a2342] bg-white p-4 text-left shadow-[6px_6px_0_#ff5a2f] dark:border-border dark:bg-card dark:shadow-[6px_6px_0_var(--color-shadow)] md:mx-auto md:max-w-[460px] md:p-7">
      <div className="flex items-center gap-3">
        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-[6px] border-2 border-[#0a2342] bg-[#eaeef5] text-[#0a2342] md:h-9 md:w-9">
          {PROFILE_ICONS[profile.code] ?? GENERIC_ICON}
        </div>
        <h2 className="min-w-0 flex-1 truncate font-serif text-[24px] font-bold leading-none text-[#0a2342] dark:text-text md:text-[26px]">
          {profile.name}
        </h2>
        {badge && (
          <span className={`flex-none whitespace-nowrap rounded border-2 border-[#0a2342] px-1 py-[2px] font-mono text-[9px] uppercase tracking-[0.04em] text-[#0a2342] md:px-1.5 md:py-[3px] md:text-[11px] md:tracking-[0.06em] ${profile.available ? 'bg-[#d6e0f0]' : 'bg-[#eaeef5]'}`}>
            {badge}
          </span>
        )}
      </div>
      <p className="mt-2.5 text-[13px] font-normal leading-[1.5] text-[#52647a] dark:text-muted md:text-[15px]">
        {description}
      </p>
      <ul className="mt-3 flex items-center gap-5 text-[13px] font-bold text-[#0a2342] dark:text-text md:text-[14px]">
        <li className="flex items-center gap-1.5">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#ff5a2f" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01" />
          </svg>
          <span>6 questions</span>
        </li>
        <li className="flex items-center gap-1.5">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#ff5a2f" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <circle cx="12" cy="12" r="9" />
            <path d="M12 7v5l3 2" />
          </svg>
          <span>4 minutes</span>
        </li>
      </ul>
      <div className="mt-4 box-border flex flex-col">
        <button
          type="button"
          onClick={() => onPrimary(profile)}
          className="box-border flex h-[52px] w-full max-w-full items-center justify-between rounded border-2 border-[#0a2342] bg-[#ff5a2f] px-5 text-[15px] font-bold text-white text-relief shadow-[3px_3px_0_#0a2342] md:h-[60px] md:text-[18px]"
        >
          {isDeveloper ? copy.placementLabel : 'Tester mon niveau'}
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M5 12h14M13 6l6 6-6 6" />
          </svg>
        </button>
        <button
          type="button"
          onClick={() => onSecondary(profile)}
          className="mt-2.5 box-border flex h-[46px] w-full max-w-full items-center justify-start gap-2.5 rounded border-2 border-[#0a2342] bg-white px-5 text-[14px] font-bold text-[#0a2342] md:h-[50px] md:text-[16px]"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#0a2342" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M4 7h10M18 7h2M4 17h2M10 17h10" />
            <circle cx="16" cy="7" r="2" />
            <circle cx="8" cy="17" r="2" />
          </svg>
          <span>Configurer mon entraînement</span>
        </button>
      </div>
    </section>
  );
};

const getSlideStep = (element: HTMLDivElement): number => {
  const first = element.children[0];
  const second = element.children[1];
  if (first instanceof HTMLElement && second instanceof HTMLElement) {
    const step = second.offsetLeft - first.offsetLeft;
    if (step > 0) return step;
  }
  return element.clientWidth;
};

const PreviousIcon = () => (
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M15 18l-6-6 6-6" />
  </svg>
);

const NextIcon = () => (
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M9 6l6 6-6 6" />
  </svg>
);

export const ProfileCarousel = ({
  profiles,
  activeProfileCode,
  onSelectProfile,
  onPlacement,
  onPersonalize,
}: Props) => {
  const items: ActiveProfile[] = profiles.length > 0 ? profiles : [FALLBACK_PROFILE];
  const initialIndex = Math.max(
    0,
    items.findIndex((profile) => profile.code === activeProfileCode)
  );
  const [index, setIndex] = useState(initialIndex);
  const scrollRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const element = scrollRef.current;
    if (!element) return;
    element.scrollLeft = initialIndex * getSlideStep(element);
  }, [initialIndex]);

  const goTo = (nextIndex: number) => {
    const element = scrollRef.current;
    const clamped = Math.max(0, Math.min(items.length - 1, nextIndex));
    if (!element) return;
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (reduceMotion) {
      element.scrollLeft = clamped * getSlideStep(element);
      return;
    }
    element.scrollTo({ left: clamped * getSlideStep(element), behavior: 'smooth' });
  };

  const handleScroll = () => {
    const element = scrollRef.current;
    if (!element || element.clientWidth === 0) return;
    const nextIndex = Math.round(element.scrollLeft / getSlideStep(element));
    setIndex(Math.max(0, Math.min(items.length - 1, nextIndex)));
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.target !== event.currentTarget) return;
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      goTo(index - 1);
    } else if (event.key === 'ArrowRight') {
      event.preventDefault();
      goTo(index + 1);
    }
  };

  const handlePrimary = async (profile: ActiveProfile) => {
    await onSelectProfile(profile);
    onPlacement(profile);
  };

  const handleSecondary = async (profile: ActiveProfile) => {
    await onSelectProfile(profile);
    onPersonalize();
  };

  if (items.length === 1) {
    return (
      <ProfileCard
        profile={items[0]}
        onPrimary={handlePrimary}
        onSecondary={handleSecondary}
      />
    );
  }

  return (
    <div className="relative w-full md:mx-auto md:max-w-[460px]">
      <div className="relative">
      <div
        ref={scrollRef}
        role="group"
        aria-roledescription="carrousel"
        aria-label="Profils"
        tabIndex={0}
        onKeyDown={handleKeyDown}
        onScroll={handleScroll}
        className="-m-[6px] flex snap-x snap-mandatory gap-6 overflow-x-auto overscroll-x-contain p-[6px] [scrollbar-width:none] [&::-webkit-scrollbar]:hidden motion-safe:scroll-smooth"
      >
        {items.map((profile, position) => (
          <div
            key={profile.code}
            role="group"
            aria-roledescription="diapositive"
            aria-label={`${position + 1} sur ${items.length}`}
            inert={index !== position}
            className="w-full shrink-0 snap-center"
          >
            <ProfileCard
              profile={profile}
              onPrimary={handlePrimary}
              onSecondary={handleSecondary}
            />
          </div>
        ))}
      </div>
      <button
        type="button"
        aria-label="Profil précédent"
        aria-disabled={index === 0}
        disabled={index === 0}
        onClick={() => goTo(index - 1)}
        className="absolute -left-[22px] top-1/2 z-10 flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded-full border-2 border-[#0a2342] bg-white text-[#0a2342] shadow-[2px_2px_0_#0a2342] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#0a2342] focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:border-[#8896a8] disabled:text-[#8896a8] disabled:opacity-40 disabled:shadow-none"
      >
        <PreviousIcon />
      </button>
      <button
        type="button"
        aria-label="Profil suivant"
        aria-disabled={index === items.length - 1}
        disabled={index === items.length - 1}
        onClick={() => goTo(index + 1)}
        className="absolute -right-[22px] top-1/2 z-10 flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded-full border-2 border-[#0a2342] bg-white text-[#0a2342] shadow-[2px_2px_0_#0a2342] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#0a2342] focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:border-[#8896a8] disabled:text-[#8896a8] disabled:opacity-40 disabled:shadow-none"
      >
        <NextIcon />
      </button>
      </div>
      <div className="mt-5 flex items-center justify-center gap-2" aria-hidden="true">
        {items.map((profile, position) => (
          <span
            key={profile.code}
            className={`h-[9px] w-[9px] rounded-full border-2 border-[#0a2342] transition-colors duration-300 ${position === index ? 'bg-[#0a2342]' : 'bg-white'}`}
          />
        ))}
      </div>
    </div>
  );
};
