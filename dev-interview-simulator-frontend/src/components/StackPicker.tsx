import { useCallback, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { createPortal } from 'react-dom';
import type { Profile } from '../api/profileApi';
import type { ActiveProfile } from '../api/activeProfile';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { backdropAnimation, panelAnimation, usePresence } from '../hooks/usePresence';
import { StackChoiceContext, type ChooseProfile } from '../hooks/useChooseProfile';

const STACK_DETAILS: Record<string, { tag: string; topics: string[] }> = {
  DEVELOPER: { tag: 'JV', topics: ['Java', 'Spring Boot', 'JPA / Hibernate', 'Tests'] },
  DEVELOPER_PHP: { tag: 'PHP', topics: ['PHP 8', 'Symfony', 'Laravel', 'Doctrine / Eloquent'] },
  DEVELOPER_DOTNET: { tag: 'C#', topics: ['C# & LINQ', 'ASP.NET Core', 'EF Core', 'async / await'] },
  DEVELOPER_NODE: { tag: 'JS', topics: ['TypeScript', 'Node.js', 'NestJS / Express', 'Prisma'] },
};

const TRUNK_TOPICS = ['SQL', 'API', 'Tests', 'Docker', 'CI / CD', 'Architecture'];

interface Choice {
  parent: Profile;
  options: Profile[];
}

const InfoButton = ({ label, open, onToggle }: { label: string; open: boolean; onToggle: () => void }) => (
  <button
    type="button"
    aria-label={label}
    aria-expanded={open}
    onClick={(event) => {
      event.stopPropagation();
      onToggle();
    }}
    className="flex h-7 w-7 shrink-0 cursor-pointer items-center justify-center border-2 border-border bg-card font-serif text-[13px] font-bold italic text-brand transition-colors hover:bg-selected focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
  >
    i
  </button>
);

const TopicBubble = ({ title, topics }: { title: string; topics: string[] }) => (
  <div className="mt-2 border-2 border-border bg-brand p-3 text-left text-cta-text">
    <p className="font-mono text-[10.5px] font-bold uppercase tracking-[0.08em]">{title}</p>
    <ul className="mt-2 flex flex-wrap gap-1.5">
      {topics.map((topic) => (
        <li key={topic} className="border border-cta-text/40 px-2 py-0.5 text-[12px] font-medium">
          {topic}
        </li>
      ))}
    </ul>
  </div>
);

const StackTile = ({ option, isNew, onPick }: { option: Profile; isNew: boolean; onPick: () => void }) => {
  const [open, setOpen] = useState(false);
  const details = STACK_DETAILS[option.code] ?? { tag: option.code.slice(0, 2), topics: [] };
  return (
    <li className="relative min-w-0">
      <div className="border-2 border-border bg-card shadow-[4px_4px_0_var(--color-shadow)] transition-transform hover:-translate-y-0.5">
        <div className="flex items-center gap-3 p-3 md:p-4">
          <button
            type="button"
            onClick={onPick}
            disabled={!option.available}
            className="flex min-w-0 flex-1 cursor-pointer items-center gap-3 text-left disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
          >
            <span className="flex h-11 w-11 shrink-0 items-center justify-center border-2 border-border bg-selected font-mono text-[13px] font-bold text-brand">
              {details.tag}
            </span>
            <span className="min-w-0 flex-1">
              <span className="flex items-center gap-2">
                <span className="truncate text-[16px] font-bold leading-tight text-text">
                  {option.stackName ?? option.name}
                </span>
                {isNew && (
                  <span className="shrink-0 bg-accent px-1.5 py-px font-mono text-[9.5px] font-bold uppercase tracking-[0.06em] text-text">
                    Nouveau
                  </span>
                )}
              </span>
              <span className="mt-0.5 block truncate text-[13px] text-muted">{option.stackFramework}</span>
            </span>
            <span aria-hidden="true" className="shrink-0 text-[18px] font-bold text-brand">→</span>
          </button>
          {details.topics.length > 0 && (
            <InfoButton
              label={`Ce que tu vas réviser en ${option.stackName ?? option.name}`}
              open={open}
              onToggle={() => setOpen((current) => !current)}
            />
          )}
        </div>
      </div>
      {open && (
        <div className="md:absolute md:inset-x-0 md:top-full md:z-10">
          <TopicBubble title="Ce que tu vas réviser" topics={details.topics} />
        </div>
      )}
    </li>
  );
};

const StackPickerDialog = ({ choice, open, onPick, onClose }: {
  choice: Choice | null;
  open: boolean;
  onPick: (profile: Profile) => void;
  onClose: () => void;
}) => {
  const panelRef = useRef<HTMLDivElement | null>(null);
  useFocusTrap(panelRef, open, onClose);
  const { mounted, leaving } = usePresence(open);
  const [trunkOpen, setTrunkOpen] = useState(false);
  const shown = choice;

  if (!mounted || !shown) return null;

  return createPortal(
    <div
      className={`fixed inset-0 z-50 flex items-end justify-center bg-black/40 md:items-center md:p-4 ${backdropAnimation(leaving)}`}
      onClick={onClose}
    >
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="stack-picker-title"
        tabIndex={-1}
        onClick={(event) => event.stopPropagation()}
        className={`max-h-[88vh] w-full overflow-y-auto border-2 border-border bg-canvas p-4 pb-6 shadow-[0_-6px_0_var(--color-accent)] md:max-w-[640px] md:p-7 md:shadow-[8px_8px_0_var(--color-accent)] ${panelAnimation(leaving)}`}
      >
        <div aria-hidden="true" className="mx-auto mb-3 h-1 w-10 bg-border/30 md:hidden" />
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <p className="font-mono text-[11px] font-bold uppercase tracking-[0.08em] text-accent-text">
              {shown.parent.name}
            </p>
            <div className="mt-1 flex items-center gap-2">
              <h2 id="stack-picker-title" className="font-serif text-[24px] font-bold leading-tight text-text md:text-[30px]">
                Choisis ta stack
              </h2>
              <InfoButton
                label="Ce que contient le test"
                open={trunkOpen}
                onToggle={() => setTrunkOpen((current) => !current)}
              />
            </div>
            <p className="mt-1 text-[13px] font-medium text-muted">6 questions · 4 minutes</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Fermer"
            className="flex h-9 w-9 shrink-0 cursor-pointer items-center justify-center border-2 border-border bg-card text-[16px] font-bold text-text hover:bg-selected focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
          >
            ✕
          </button>
        </div>
        {trunkOpen && <TopicBubble title="Ta stack + un tronc commun" topics={TRUNK_TOPICS} />}
        <ul className="mt-5 grid grid-cols-1 gap-3 md:grid-cols-2 md:gap-4">
          {shown.options.map((option) => (
            <StackTile
              key={option.code}
              option={option}
              isNew={option.parentProfileId != null}
              onPick={() => onPick(option)}
            />
          ))}
        </ul>
      </div>
    </div>,
    document.body
  );
};

export const StackChoiceProvider = ({ profiles, children }: { profiles: Profile[]; children: ReactNode }) => {
  const [choice, setChoice] = useState<Choice | null>(null);
  const [open, setOpen] = useState(false);
  const resolver = useRef<((profile: ActiveProfile | null) => void) | null>(null);

  const chooseProfile = useCallback<ChooseProfile>((profile) => {
    const parent = profiles.find((item) => item.code === profile.code && item.parentProfileId == null);
    const stacks = parent
      ? profiles.filter((item) => item.parentProfileId === parent.id && item.available)
      : [];
    if (!parent || stacks.length === 0) return Promise.resolve(profile);
    return new Promise((resolve) => {
      resolver.current?.(null);
      resolver.current = resolve;
      setChoice({ parent, options: [parent, ...stacks] });
      setOpen(true);
    });
  }, [profiles]);

  const settle = useCallback((profile: ActiveProfile | null) => {
    resolver.current?.(profile);
    resolver.current = null;
    setOpen(false);
  }, []);

  const close = useCallback(() => settle(null), [settle]);
  const pick = useCallback((profile: Profile) => settle(profile), [settle]);

  const value = useMemo(() => chooseProfile, [chooseProfile]);

  return (
    <StackChoiceContext.Provider value={value}>
      {children}
      <StackPickerDialog choice={choice} open={open} onPick={pick} onClose={close} />
    </StackChoiceContext.Provider>
  );
};
