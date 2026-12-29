import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import type { Profile } from '../api/profileApi';
import { SkeletonBar } from './common/Skeleton';
import type { ActiveProfile } from '../api/activeProfile';

const TECHS: { name: string; profileCode: string }[] = [
  { name: 'RAG', profileCode: 'AI_ENGINEER' },
  { name: 'Java', profileCode: 'DEVELOPER' },
  { name: 'Kubernetes', profileCode: 'DEVOPS_CLOUD' },
  { name: 'LLM & API', profileCode: 'AI_ENGINEER' },
  { name: 'Spring Boot', profileCode: 'DEVELOPER' },
  { name: 'PHP & Symfony', profileCode: 'DEVELOPER_PHP' },
  { name: 'Docker', profileCode: 'DEVOPS_CLOUD' },
  { name: 'Python & pandas', profileCode: 'DATA_SCIENCE' },
  { name: 'Sécurité web', profileCode: 'CYBERSECURITY' },
  { name: 'React', profileCode: 'DEVELOPER' },
  { name: 'C# / .NET', profileCode: 'DEVELOPER_DOTNET' },
  { name: 'Agents & outils', profileCode: 'AI_ENGINEER' },
  { name: 'Cloud', profileCode: 'DEVOPS_CLOUD' },
  { name: 'Machine learning', profileCode: 'DATA_SCIENCE' },
  { name: 'Agile & Scrum', profileCode: 'IT_PROJECT_MANAGER' },
  { name: 'SQL / PostgreSQL', profileCode: 'DEVELOPER' },
  { name: 'Node.js', profileCode: 'DEVELOPER_NODE' },
  { name: 'Prompt engineering', profileCode: 'AI_ENGINEER' },
  { name: 'CI / CD', profileCode: 'DEVOPS_CLOUD' },
  { name: 'IAM & authent.', profileCode: 'CYBERSECURITY' },
  { name: 'System Design', profileCode: 'DEVELOPER' },
  { name: 'Laravel', profileCode: 'DEVELOPER_PHP' },
  { name: 'Deep learning', profileCode: 'DATA_SCIENCE' },
  { name: 'Sécurité IA', profileCode: 'AI_ENGINEER' },
  { name: 'Infra as Code', profileCode: 'DEVOPS_CLOUD' },
  { name: 'Planification', profileCode: 'IT_PROJECT_MANAGER' },
  { name: 'Cryptographie', profileCode: 'CYBERSECURITY' },
  { name: 'Architecture', profileCode: 'DEVELOPER' },
  { name: 'TypeScript', profileCode: 'DEVELOPER_NODE' },
  { name: 'Statistiques', profileCode: 'DATA_SCIENCE' },
  { name: 'Évaluation & tests', profileCode: 'AI_ENGINEER' },
  { name: 'Observabilité', profileCode: 'DEVOPS_CLOUD' },
  { name: 'Détection & SOC', profileCode: 'CYBERSECURITY' },
  { name: 'Pilotage & KPI', profileCode: 'IT_PROJECT_MANAGER' },
  { name: 'JPA / Hibernate', profileCode: 'DEVELOPER' },
  { name: 'SQL & données', profileCode: 'DATA_SCIENCE' },
  { name: 'Sécurité réseau', profileCode: 'CYBERSECURITY' },
  { name: 'Gestion des risques', profileCode: 'IT_PROJECT_MANAGER' },
  { name: 'Testing', profileCode: 'DEVELOPER' },
  { name: 'Visualisation', profileCode: 'DATA_SCIENCE' },
  { name: 'Sécurité cloud', profileCode: 'CYBERSECURITY' },
  { name: 'Parties prenantes', profileCode: 'IT_PROJECT_MANAGER' },
  { name: 'Git', profileCode: 'DEVELOPER' },
];

const SCROLL_RATIO = 0.7;
const EDGE_TOLERANCE_PX = 2;
const CHIP_SLOT_CLASS = 'h-5 shrink-0 px-2.5 md:h-6 md:px-3';
const SKELETON_WIDTHS = ['w-14', 'w-20', 'w-16', 'w-24', 'w-12', 'w-20', 'w-16', 'w-14', 'w-24', 'w-16'];
const ARROW_CLASS =
  'absolute top-1/2 z-10 hidden h-7 w-7 -translate-y-1/2 items-center justify-center rounded-full border border-border/30 bg-card text-text shadow-sm transition-opacity hover:text-brand focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent md:flex';

interface TechItem {
  name: string;
  profile: Profile;
}

const buildItems = (profiles: Profile[]): TechItem[] => {
  const available = new Map(profiles.filter((profile) => profile.available).map((profile) => [profile.code, profile]));
  return TECHS.flatMap(({ name, profileCode }) => {
    const profile = available.get(profileCode);
    return profile ? [{ name, profile }] : [];
  });
};

const RibbonSkeleton = () => (
  <div className="mx-auto max-w-6xl md:px-10">
    <div role="status" aria-live="polite" className="flex items-center gap-1.5 overflow-hidden px-4 py-1 sm:px-6 md:px-1 md:py-1.5">
      <span className="sr-only">Chargement des technos…</span>
      {SKELETON_WIDTHS.map((width, index) => (
        <span key={index} aria-hidden="true" className={`${CHIP_SLOT_CLASS} flex items-center`}>
          <SkeletonBar className={`h-2.5 ${width}`} />
        </span>
      ))}
    </div>
  </div>
);

const useScrollEdges = (trackRef: React.RefObject<HTMLDivElement | null>, itemCount: number) => {
  const [edges, setEdges] = useState({ atStart: true, atEnd: true });

  const update = useCallback(() => {
    const track = trackRef.current;
    if (!track) return;
    setEdges({
      atStart: track.scrollLeft <= EDGE_TOLERANCE_PX,
      atEnd: track.scrollLeft + track.clientWidth >= track.scrollWidth - EDGE_TOLERANCE_PX,
    });
  }, [trackRef]);

  useEffect(() => {
    const track = trackRef.current;
    if (!track) return;
    update();
    const observer = new ResizeObserver(update);
    observer.observe(track);
    return () => observer.disconnect();
  }, [trackRef, itemCount, update]);

  return { ...edges, update };
};

interface Props {
  profiles: Profile[];
  loading?: boolean;
  onSelectProfile: (profile: ActiveProfile) => boolean | Promise<boolean>;
}

export const TechRibbon = ({ profiles, loading = false, onSelectProfile }: Props) => {
  const trackRef = useRef<HTMLDivElement>(null);
  const items = useMemo(() => buildItems(profiles), [profiles]);
  const { atStart, atEnd, update } = useScrollEdges(trackRef, items.length);

  const scrollByPage = (direction: 1 | -1) => {
    const track = trackRef.current;
    if (!track) return;
    track.scrollBy({ left: direction * track.clientWidth * SCROLL_RATIO, behavior: 'smooth' });
  };

  if (loading) {
    return (
      <div className="w-full bg-selected">
        <RibbonSkeleton />
      </div>
    );
  }

  return (
    <nav aria-label="Technos et thèmes" className="w-full bg-selected">
      <div className="relative mx-auto max-w-6xl md:px-10">
        <button
          type="button"
          aria-label="Technos précédentes"
          onClick={() => scrollByPage(-1)}
          className={`${ARROW_CLASS} left-2 ${atStart ? 'pointer-events-none opacity-0' : 'opacity-100'}`}
        >
          <ChevronLeft className="h-4 w-4" aria-hidden="true" />
        </button>
        <div
          ref={trackRef}
          onScroll={update}
          className={`tech-ribbon-track flex snap-x items-center gap-1.5 overflow-x-auto scroll-smooth px-4 py-1 sm:px-6 md:px-1 md:py-1.5 ${atStart ? '' : 'tech-ribbon-fade-start'} ${atEnd ? '' : 'tech-ribbon-fade-end'}`}
        >
          {items.length === 0 ? (
            <span aria-hidden="true" className="h-5 md:h-6" />
          ) : (
            items.map(({ name, profile }) => (
              <button
                key={`${profile.code}-${name}`}
                type="button"
                title={`Profil ${profile.name}`}
                onClick={() => void onSelectProfile(profile)}
                className="shrink-0 snap-start whitespace-nowrap rounded-full px-2.5 py-0.5 font-mono text-[10.5px] font-medium uppercase leading-4 md:px-3 md:py-1 tracking-[0.06em] text-text/85 transition-colors hover:bg-card hover:text-brand focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent md:text-[12px]"
              >
                {name}
              </button>
            ))
          )}
        </div>
        <button
          type="button"
          aria-label="Technos suivantes"
          onClick={() => scrollByPage(1)}
          className={`${ARROW_CLASS} right-2 ${atEnd ? 'pointer-events-none opacity-0' : 'opacity-100'}`}
        >
          <ChevronRight className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>
    </nav>
  );
};
