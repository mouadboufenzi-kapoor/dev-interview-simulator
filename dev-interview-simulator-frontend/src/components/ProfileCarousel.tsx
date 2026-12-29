import { useEffect, useRef, useState } from 'react';
import type { KeyboardEvent, ReactNode } from 'react';
import { isTopLevelProfile, type Profile } from '../api/profileApi';
import { useChooseProfile } from '../hooks/useChooseProfile';
import {
  DEFAULT_PROFILE_CODE,
  FALLBACK_PROFILE,
  type ActiveProfile,
} from '../api/activeProfile';
import { useHasCompletedGuestTest } from '../hooks/useHasCompletedGuestTest';
import { DEVELOPER_PROFILE_DESCRIPTION } from '../content/landing';

interface Props {
  profiles: Profile[];
  activeProfileCode?: string;
  onSelectProfile: (profile: ActiveProfile) => boolean | Promise<boolean>;
  onPlacement: (profile: ActiveProfile) => void;
  onPersonalize: () => void;
}

const COPY = {
  default: {
    placementLabel: 'Tester mon niveau',
  },
  returning: {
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
  const description = isDeveloper ? DEVELOPER_PROFILE_DESCRIPTION : profile.description;
  const badge = profile.available ? 'Disponible' : profile.announced ? 'Bientôt' : null;

  return (
    <section className="box-border w-full max-w-full rounded-none border-2 border-[#0a2342] bg-white p-4 text-left shadow-[6px_6px_0_#ff5a2f] dark:border-border dark:bg-card dark:shadow-[6px_6px_0_var(--color-shadow)] md:mx-auto md:max-w-[460px] md:p-7">
      <div className="flex items-center gap-3">
        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-none border-2 border-[#0a2342] bg-[#eaeef5] text-[#0a2342] md:h-9 md:w-9">
          {PROFILE_ICONS[profile.code] ?? GENERIC_ICON}
        </div>
        <h2 className="min-w-0 flex-1 truncate font-serif text-[24px] font-bold leading-[1.12] tracking-[-0.02em] text-brand md:text-[28px]">
          {profile.name}
        </h2>
        {badge && (
          <span className={`hidden flex-none whitespace-nowrap rounded-none border-2 border-[#0a2342] px-1 py-[2px] font-mono text-[9px] uppercase tracking-[0.04em] text-[#0a2342] md:inline-block md:px-1.5 md:py-[3px] md:text-[11px] md:tracking-[0.06em] ${profile.available ? 'bg-[#d6e0f0]' : 'bg-[#eaeef5]'}`}>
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
      {profile.available && (
      <div className="mt-4 box-border flex flex-col">
        <button
          type="button"
          onClick={() => onPrimary(profile)}
          className="box-border flex h-[52px] w-full max-w-full items-center justify-between rounded-none border-2 border-[#0a2342] bg-[#ff5a2f] px-5 text-[15px] font-bold text-white text-relief shadow-[3px_3px_0_#0a2342] md:h-[60px] md:text-[18px]"
        >
          {isDeveloper ? copy.placementLabel : 'Tester mon niveau'}
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M5 12h14M13 6l6 6-6 6" />
          </svg>
        </button>
        <button
          type="button"
          onClick={() => onSecondary(profile)}
          className="mt-2.5 box-border flex h-[46px] w-full max-w-full items-center justify-start gap-2.5 rounded-none border-2 border-[#0a2342] bg-white px-5 text-[14px] font-bold text-[#0a2342] md:h-[50px] md:text-[16px]"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#0a2342" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M4 7h10M18 7h2M4 17h2M10 17h10" />
            <circle cx="16" cy="7" r="2" />
            <circle cx="8" cy="17" r="2" />
          </svg>
          <span>Configurer mon entraînement</span>
        </button>
      </div>
      )}
    </section>
  );
};

/**
 * Glissement à l'arrivée après un bouclage : la carte du nouvel extrême entre
 * depuis le côté d'où l'on vient, pour que le passage reste visible.
 */
const playWrapAnimation = (element: HTMLDivElement, direction: 'prev' | 'next'): void => {
  const offset = direction === 'prev' ? -64 : 64;
  element.animate(
    [
      { transform: `translateX(${offset}px)`, opacity: 0.15 },
      { transform: 'translateX(0px)', opacity: 1 },
    ],
    { duration: 280, easing: 'cubic-bezier(0.22, 0.61, 0.36, 1)' }
  );
};

/** Déplacement immédiat, même si le conteneur a `scroll-behavior: smooth`. */
const jumpTo = (element: HTMLDivElement, position: number): void => {
  const previous = element.style.scrollBehavior;
  element.style.scrollBehavior = 'auto';
  element.scrollLeft = position;
  element.style.scrollBehavior = previous;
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
  const chooseProfile = useChooseProfile();
  const topLevel = profiles.filter(isTopLevelProfile);
  const items: ActiveProfile[] = topLevel.length > 0 ? topLevel : [FALLBACK_PROFILE];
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
    if (!element) return;
    const count = items.length;
    // Boucle : après le dernier profil on revient au premier, et inversement.
    const target = ((nextIndex % count) + count) % count;
    const wrapped = nextIndex < 0 || nextIndex >= count;
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    // En cas de bouclage, on saute directement : un défilement fluide ferait
    // défiler toutes les cartes d'un coup dans le sens inverse.
    if (reduceMotion || wrapped) {
      jumpTo(element, target * getSlideStep(element));
      setIndex(target);
      if (wrapped && !reduceMotion) {
        playWrapAnimation(element, nextIndex >= count ? 'next' : 'prev');
      }
      return;
    }
    element.scrollTo({ left: target * getSlideStep(element), behavior: 'smooth' });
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
    const chosen = await chooseProfile(profile);
    if (!chosen) return;
    const selected = await onSelectProfile(chosen);
    if (!selected) return;
    onPlacement(chosen);
  };

  const handleSecondary = async (profile: ActiveProfile) => {
    const chosen = await chooseProfile(profile);
    if (!chosen) return;
    const selected = await onSelectProfile(chosen);
    if (!selected) return;
    onPersonalize();
  };

  // Pas de rendu spécial pour un seul profil : la structure du carrousel est
  // toujours la même, sinon les flèches apparaissent après le chargement des
  // profils et font sauter la carte.
  const showArrows = items.length > 1;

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
      {showArrows && (
        <>
          <button
            type="button"
            aria-label="Profil précédent"
            onClick={() => goTo(index - 1)}
            className="absolute -left-[22px] top-1/2 z-10 flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded-none border-2 border-[#0a2342] bg-white text-[#0a2342] shadow-[2px_2px_0_#0a2342] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#0a2342] focus-visible:ring-offset-2"
          >
            <PreviousIcon />
          </button>
          <button
            type="button"
            aria-label="Profil suivant"
            onClick={() => goTo(index + 1)}
            className="absolute -right-[22px] top-1/2 z-10 flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded-none border-2 border-[#0a2342] bg-white text-[#0a2342] shadow-[2px_2px_0_#0a2342] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#0a2342] focus-visible:ring-offset-2"
          >
            <NextIcon />
          </button>
        </>
      )}
      </div>
      <div className="mt-5 flex items-center justify-center gap-2" aria-hidden="true">
        {items.map((profile, position) => (
          <span
            key={profile.code}
            className={`h-[9px] w-[9px] rounded-none border-2 border-[#0a2342] transition-colors duration-300 ${position === index ? 'bg-[#0a2342]' : 'bg-white'}`}
          />
        ))}
      </div>
    </div>
  );
};
