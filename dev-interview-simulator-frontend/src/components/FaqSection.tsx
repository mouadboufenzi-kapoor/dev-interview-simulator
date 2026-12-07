import { useRef, useState } from 'react';
import type { KeyboardEvent } from 'react';
import { ChevronRight } from 'lucide-react';
import { FAQ_ITEMS } from '../content/landing';

export const FaqSection = () => {
  const [activeId, setActiveId] = useState<string>(FAQ_ITEMS[0]?.id ?? '');
  const tabRefs = useRef<Record<string, HTMLButtonElement | null>>({});
  const activeIndex = Math.max(
    0,
    FAQ_ITEMS.findIndex((item) => item.id === activeId)
  );
  const activeItem = FAQ_ITEMS[activeIndex];

  if (!activeItem) return null;

  // Onglets : le focus suit la sélection, avec bouclage haut/bas (pattern ARIA).
  const focusTab = (index: number) => {
    const next = FAQ_ITEMS[(index + FAQ_ITEMS.length) % FAQ_ITEMS.length];
    setActiveId(next.id);
    tabRefs.current[next.id]?.focus();
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLButtonElement>, index: number) => {
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      focusTab(index + 1);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      focusTab(index - 1);
    } else if (event.key === 'Home') {
      event.preventDefault();
      focusTab(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      focusTab(FAQ_ITEMS.length - 1);
    }
  };

  return (
    <section
      id="faq"
      aria-labelledby="faq-title"
      className="scroll-mt-20 text-left pb-10 md:pb-14"
    >
      <p className="font-mono text-[12px] uppercase tracking-[0.1em] text-[#52647a] dark:text-muted">
        Questions fréquentes
      </p>
      <h2
        id="faq-title"
        className="mt-3.5 text-[24px] font-bold leading-tight text-text md:text-[30px]"
      >
        Avant de te lancer
      </h2>
      <div className="mt-6 grid w-full gap-5 md:grid-cols-[minmax(260px,360px)_1fr]">
        <div
          role="tablist"
          aria-orientation="vertical"
          aria-label="Questions fréquentes"
          className="flex flex-col gap-3"
        >
          {FAQ_ITEMS.map((item, index) => {
            const selected = item.id === activeId;
            return (
              <button
                key={item.id}
                ref={(node) => {
                  tabRefs.current[item.id] = node;
                }}
                type="button"
                role="tab"
                id={`faq-question-${item.id}`}
                aria-selected={selected}
                aria-controls={`faq-answer-${item.id}`}
                tabIndex={selected ? 0 : -1}
                onClick={() => setActiveId(item.id)}
                onKeyDown={(event) => handleKeyDown(event, index)}
                className={`flex min-h-11 w-full items-center justify-between gap-3 rounded-[6px] border-2 border-border px-[18px] py-4 text-left text-[16px] font-semibold ${
                  selected
                    ? 'bg-selected text-text shadow-[inset_4px_0_0_var(--color-accent)]'
                    : 'bg-card text-text'
                }`}
              >
                <span>{item.question}</span>
                <ChevronRight
                  aria-hidden="true"
                  size={18}
                  strokeWidth={2.5}
                  className={`shrink-0 ${selected ? 'text-accent' : 'text-muted'}`}
                />
              </button>
            );
          })}
        </div>
        <div className="rounded-[6px] border-2 border-border bg-card p-[18px] md:min-h-[188px]">
          {FAQ_ITEMS.map((item) => (
            <div
              key={item.id}
              role="tabpanel"
              id={`faq-answer-${item.id}`}
              aria-labelledby={`faq-question-${item.id}`}
              tabIndex={item.id === activeId ? 0 : -1}
              hidden={item.id !== activeId}
            >
              <h3 className="text-[16px] font-semibold text-text">{item.question}</h3>
              <p className="mt-2 text-[15px] leading-[1.55] text-muted">{item.answer}</p>
            </div>
          ))}
        </div>
      </div>
    </section>
  );
};
