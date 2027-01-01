import { useState } from 'react';
import { HOW_IT_WORKS_STEPS } from '../content/landing';
import { LaboboAvatar } from './LaboboAvatar';

const stepNumber = (index: number) => String(index + 1).padStart(2, '0');

export const HowItWorksSection = () => {
  const [openStep, setOpenStep] = useState<string | null>(null);

  return (
    <section
      id="comment-ca-marche"
      aria-labelledby="how-it-works-title"
      className="scroll-mt-20 text-left pb-10 md:pb-14"
    >
      <p className="font-mono text-[12px] uppercase tracking-[0.1em] text-[#52647a] dark:text-muted">
        Comment ça marche
      </p>
      <h2
        id="how-it-works-title"
        className="mt-3.5 text-[24px] font-bold leading-tight text-text md:text-[30px]"
      >
        Du premier test à la progression
      </h2>

      <ol className="mt-6 hidden grid-cols-4 gap-4 md:grid">
        {HOW_IT_WORKS_STEPS.map((step, index) => (
          <li
            key={step.id}
            className={`relative rounded-[6px] border-2 bg-card p-5 ${
              step.labobo ? 'border-accent shadow-[4px_4px_0_var(--color-accent)]' : 'border-border shadow-elevated'
            }`}
          >
            {step.labobo && <LaboboAvatar size={34} className="absolute right-4 top-4" />}
            <span
              aria-hidden="true"
              className="flex h-[38px] w-[38px] items-center justify-center rounded-full bg-brand font-mono text-[12px] font-bold text-card"
            >
              {stepNumber(index)}
            </span>
            <h3 className="mt-3.5 text-[18px] font-bold text-text">{step.title}</h3>
            <p className="mt-1.5 text-[14px] leading-[1.5] text-muted">{step.description}</p>
          </li>
        ))}
      </ol>

      <ol className="mt-5 space-y-3 md:hidden">
        {HOW_IT_WORKS_STEPS.map((step, index) => {
          const open = openStep === step.id;
          return (
            <li
              key={step.id}
              className={`rounded-[6px] border-2 bg-card ${
                step.labobo ? 'border-accent shadow-[4px_4px_0_var(--color-accent)]' : 'border-border shadow-elevated'
              }`}
            >
              <button
                type="button"
                onClick={() => setOpenStep(open ? null : step.id)}
                aria-expanded={open}
                aria-controls={`how-step-${step.id}`}
                className="flex w-full items-center gap-3.5 px-3.5 py-3 text-left"
              >
                <span
                  aria-hidden="true"
                  className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-brand font-mono text-[12px] font-bold text-card"
                >
                  {stepNumber(index)}
                </span>
                <h3 className="flex-1 text-[16px] font-bold text-text">{step.title}</h3>
                {step.labobo && <LaboboAvatar size={30} />}
              </button>
              {open && (
                <p id={`how-step-${step.id}`} className="px-3.5 pb-3.5 pl-[64px] text-[14px] leading-[1.5] text-muted">
                  {step.description}
                </p>
              )}
            </li>
          );
        })}
      </ol>
      <p className="mt-3 font-mono text-[11px] text-muted md:hidden">Touche une étape pour le détail</p>
    </section>
  );
};
