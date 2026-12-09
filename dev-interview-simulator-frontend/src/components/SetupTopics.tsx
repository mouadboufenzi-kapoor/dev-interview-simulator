import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { Category, Skill } from '../types';
import { Loader2 } from 'lucide-react';

const DESKTOP_QUERY = '(min-width: 1024px)';

const isDesktopViewport = () =>
  typeof window !== 'undefined' && window.matchMedia(DESKTOP_QUERY).matches;

type TechnologyItem = {
  key: string;
  name: string;
  selected: boolean;
  onToggle: () => void;
};

interface Props {
  categories: Category[];
  skills: Skill[];
  selectedCategoryIds: number[];
  selectedSkillIds: number[];
  onToggleCategory: (id: number) => void;
  onToggleSkill: (id: number) => void;
  onClear: () => void;
  loading: boolean;
  error: string | null;
  onExpand?: () => void;
}

const chipClass = (selected: boolean) =>
  `min-h-0 rounded-full border px-2 py-1 text-xs leading-4 transition cursor-pointer sm:min-h-11 sm:border-2 sm:px-3 sm:py-2 lg:min-h-8 lg:border lg:px-2.5 lg:py-1 lg:text-[11px] ${
    selected
      ? 'border-navy-900 bg-navy-100 font-semibold text-navy-900'
      : 'border-border bg-surface text-ink-secondary'
  }`;

const moreClass =
  'min-h-0 rounded-full border border-brand bg-brand px-2 py-1 text-xs leading-4 text-cta-text sm:min-h-11 sm:border-2 sm:px-3 sm:py-2 lg:min-h-8 lg:border lg:px-2.5 lg:py-1 lg:text-[11px]';

export const SetupTopics = ({
  categories,
  skills,
  selectedCategoryIds,
  selectedSkillIds,
  onToggleCategory,
  onToggleSkill,
  loading,
  error,
  onExpand,
}: Props) => {
  const [expanded, setExpanded] = useState(false);
  const [isDesktop, setIsDesktop] = useState(isDesktopViewport);
  // Nombre de puces affichées ; null = mesure en cours (tout est rendu).
  const [visibleCount, setVisibleCount] = useState<number | null>(null);
  const containerRef = useRef<HTMLDivElement>(null);
  const moreMeasureRef = useRef<HTMLSpanElement>(null);

  useEffect(() => {
    const mediaQuery = window.matchMedia(DESKTOP_QUERY);
    const handleChange = (event: MediaQueryListEvent) => setIsDesktop(event.matches);
    mediaQuery.addEventListener('change', handleChange);
    return () => mediaQuery.removeEventListener('change', handleChange);
  }, []);

  // Un redimensionnement change la largeur disponible : on remesure.
  useEffect(() => {
    const handleResize = () => setVisibleCount(null);
    window.addEventListener('resize', handleResize);
    return () => window.removeEventListener('resize', handleResize);
  }, []);

  const items: TechnologyItem[] = [
    ...categories.map((category) => ({
      key: `category-${category.id}`,
      name: category.name,
      selected: selectedCategoryIds.includes(category.id),
      onToggle: () => onToggleCategory(category.id),
    })),
    ...skills.map((skill) => ({
      key: `skill-${skill.id}`,
      name: skill.name,
      selected: selectedSkillIds.includes(skill.id),
      onToggle: () => onToggleSkill(skill.id),
    })),
  ];
  const signature = items.map((item) => item.key).join('|');

  // Nouvelle liste, nouveau breakpoint ou repli : on repart d'une mesure pleine.
  useLayoutEffect(() => {
    setVisibleCount(null);
  }, [signature, isDesktop, expanded]);

  // Coupe la liste sur des lignes PLEINES : le bouton « + N autres » doit tenir
  // à la fin de la dernière ligne affichée, jamais après une ligne incomplète.
  useLayoutEffect(() => {
    if (expanded || visibleCount !== null) return;
    const container = containerRef.current;
    if (!container || items.length === 0) return;
    const chips = Array.from(container.querySelectorAll<HTMLElement>('[data-chip]'));
    if (chips.length === 0) return;

    const gap = Number.parseFloat(getComputedStyle(container).columnGap || '0') || 0;
    const available = container.clientWidth;
    const maxRows = isDesktop ? 1 : 2;
    const moreWidth = moreMeasureRef.current?.offsetWidth ?? 0;

    // Répartition réelle des puces en lignes.
    const rows: number[][] = [[]];
    let rowWidth = 0;
    chips.forEach((chip, index) => {
      const chipWidth = chip.offsetWidth;
      const row = rows[rows.length - 1];
      const nextWidth = row.length === 0 ? chipWidth : rowWidth + gap + chipWidth;
      if (nextWidth > available && row.length > 0) {
        rows.push([index]);
        rowWidth = chipWidth;
      } else {
        row.push(index);
        rowWidth = nextWidth;
      }
    });

    const kept = rows.slice(0, maxRows);
    const lastRow = kept[kept.length - 1];
    let lastRowWidth = lastRow.reduce(
      (sum, index, position) => sum + chips[index].offsetWidth + (position > 0 ? gap : 0),
      0
    );
    // On retire des puces de la fin de la dernière ligne tant que le bouton
    // n'y tient pas (on garde toujours au moins une puce).
    while (lastRow.length > 1 && lastRowWidth + gap + moreWidth > available) {
      const removed = lastRow.pop();
      if (removed === undefined) break;
      lastRowWidth -= chips[removed].offsetWidth + gap;
    }

    const count = kept.reduce((sum, row) => sum + row.length, 0);
    setVisibleCount(Math.max(1, count));
  }, [visibleCount, expanded, isDesktop, items.length, signature]);

  const shownCount = visibleCount ?? items.length;
  const hiddenCount = Math.max(0, items.length - shownCount);

  const toggleExpanded = () => {
    const next = !expanded;
    setExpanded(next);
    if (next) onExpand?.();
  };

  return (
    <div className="w-full text-left">
      <h2 className="text-[13px] font-semibold text-text sm:text-sm">
        Technologies / compétences <span className="font-normal text-muted">· optionnel</span>
      </h2>

      {loading ? (
        <div className="mt-3 flex min-h-11 items-center gap-2 text-xs text-muted">
          <Loader2 className="h-3.5 w-3.5 animate-spin" />
          Chargement des technologies…
        </div>
      ) : error ? (
        <p className="mt-3 text-xs text-crimson-700">{error}</p>
      ) : categories.length === 0 && skills.length === 0 ? (
        <p className="mt-3 text-xs text-muted">
          Aucun thème pour ce niveau : lance sans thème.
        </p>
      ) : (
        <div className="relative mt-1.5 sm:mt-2">
          {/* Gabarit invisible : donne la largeur réelle du bouton « + N autres »
              avant qu'il ne soit affiché, pour le caler sur la ligne. */}
          <span
            ref={moreMeasureRef}
            aria-hidden="true"
            className={`${moreClass} invisible pointer-events-none absolute left-0 top-0`}
          >
            + 99 autres
          </span>

          <div
            id="setup-technologies"
            ref={containerRef}
            className="flex flex-wrap gap-1.5 sm:gap-2"
          >
            {items.map((item, index) => (
              <button
                key={item.key}
                data-chip=""
                type="button"
                onClick={item.onToggle}
                aria-pressed={item.selected}
                className={`${chipClass(item.selected)} ${
                  !expanded && index >= shownCount ? 'hidden' : ''
                }`}
              >
                {item.name}
              </button>
            ))}

            {!expanded && hiddenCount > 0 && (
              <button
                type="button"
                onClick={toggleExpanded}
                aria-expanded={expanded}
                aria-controls="setup-technologies"
                className={moreClass}
              >
                + {hiddenCount} autres
              </button>
            )}

            {expanded && (
              <button
                type="button"
                onClick={toggleExpanded}
                aria-expanded={expanded}
                aria-controls="setup-technologies"
                className={moreClass}
              >
                Voir moins
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
