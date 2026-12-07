import { HOW_IT_WORKS_STEPS } from '../content/landing';

export const HowItWorksSection = () => (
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
    <ol className="mt-6 grid grid-cols-1 gap-3 md:grid-cols-3 md:gap-5">
      {HOW_IT_WORKS_STEPS.map((step, index) => (
        <li
          key={step.id}
          className="rounded-[6px] border-2 border-border bg-card p-[22px] shadow-elevated"
        >
          <span
            aria-hidden="true"
            className="flex h-[42px] w-[42px] items-center justify-center rounded-full bg-brand font-mono text-[13px] font-bold text-card"
          >
            {String(index + 1).padStart(2, '0')}
          </span>
          <h3 className="mt-4 text-[20px] font-bold text-text">{step.title}</h3>
          <p className="mt-2 text-[15px] leading-[1.5] text-muted">{step.description}</p>
        </li>
      ))}
    </ol>
  </section>
);
