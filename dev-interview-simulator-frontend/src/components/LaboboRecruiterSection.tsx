import { useState } from 'react';
import { LaboboAvatar } from './LaboboAvatar';
import { LABOBO_RECRUITER_TRAITS } from '../content/landing';

const DebriefExample = () => (
  <figure
    aria-label="Exemple de débrief de Labobo"
    className="rounded-[6px] border-2 border-border bg-card p-4 shadow-elevated md:p-6"
  >
    <div className="flex items-center gap-3 border-b-2 border-border-subtle pb-3.5">
      <LaboboAvatar size={44} />
      <div className="min-w-0">
        <p className="text-[16px] font-bold text-text">Labobo</p>
        <p className="font-mono text-[11px] uppercase tracking-[0.06em] text-muted">Tech lead Java</p>
      </div>
      <span className="ml-auto -rotate-6 whitespace-nowrap border-[3px] border-accent px-2.5 py-1 font-mono text-[12px] font-bold tracking-[0.12em] text-accent md:text-[13px]">
        EN BALANCE
      </span>
    </div>
    <p className="mt-3.5 font-mono text-[11px] uppercase tracking-[0.06em] text-muted">
      Exemple · Développeur Java · 4/6
    </p>
    <blockquote className="mt-2 text-[14px] font-medium leading-[1.55] text-text md:text-[15px]">
      Si t'étais en face de moi, tes bases Spring tiendraient. Mais sur les <strong>transactions JPA</strong>, je
      t'aurais senti hésiter. Ça se corrige vite.
    </blockquote>
    <div className="mt-3.5 flex flex-wrap gap-2">
      <span className="border-2 border-border bg-success-soft px-2 py-1 font-mono text-[11px] font-bold text-text">
        ✓ SPRING BOOT
      </span>
      <span className="border-2 border-border bg-danger-soft px-2 py-1 font-mono text-[11px] font-bold text-text">
        ✗ TRANSACTIONS JPA
      </span>
    </div>
    <div
      aria-hidden="true"
      className="mt-4 flex items-center justify-between gap-3 border-2 border-border bg-accent px-4 py-2.5 text-[14px] font-bold text-card shadow-[3px_3px_0_var(--color-border)] md:text-[15px]"
    >
      <span>
        Simulation ciblée JPA<span className="hidden md:inline"> · 6 questions</span>
      </span>
      <span>→</span>
    </div>
  </figure>
);

export const LaboboRecruiterSection = () => {
  const [openTrait, setOpenTrait] = useState<string | null>(null);

  return (
    <section
      id="ton-recruteur"
      aria-labelledby="labobo-recruiter-title"
      className="scroll-mt-20 pt-4 pb-10 text-left md:pt-0 md:pb-14"
    >
      <p className="font-mono text-[12px] uppercase tracking-[0.1em] text-muted">Ton recruteur</p>
      <h2
        id="labobo-recruiter-title"
        className="mt-3.5 text-[24px] font-bold leading-tight text-text md:text-[30px]"
      >
        Derrière chaque test, <span className="text-accent">Labobo te juge.</span>
      </h2>
      <div className="mt-6 grid grid-cols-1 gap-7 md:grid-cols-[1.15fr_1fr] md:items-start md:gap-10">
        <DebriefExample />
        <div className="md:pt-3">
          <ul className="space-y-4 md:space-y-6">
            {LABOBO_RECRUITER_TRAITS.map((trait) => {
              const open = openTrait === trait.id;
              return (
                <li key={trait.id} className="flex items-start gap-3.5">
                  <span
                    aria-hidden="true"
                    className="flex h-10 w-10 shrink-0 items-center justify-center border-2 border-border bg-brand font-mono text-[13px] font-bold text-card shadow-[3px_3px_0_var(--color-accent)]"
                  >
                    {trait.icon}
                  </span>
                  <div className="min-w-0">
                    <p className="flex items-center gap-2 text-[15px] font-bold text-text md:text-[16px]">
                      {trait.title}
                      <button
                        type="button"
                        onClick={() => setOpenTrait(open ? null : trait.id)}
                        aria-expanded={open}
                        aria-controls={`labobo-trait-${trait.id}`}
                        aria-label={`En savoir plus : ${trait.title}`}
                        className={`flex h-[18px] w-[18px] shrink-0 items-center justify-center border-[1.5px] font-mono text-[11px] font-bold transition ${
                          open ? 'border-accent bg-accent text-card' : 'border-muted text-muted hover:border-text hover:text-text'
                        }`}
                      >
                        i
                      </button>
                    </p>
                    <p className="mt-0.5 text-[14px] text-muted">{trait.summary}</p>
                    {open && (
                      <p
                        id={`labobo-trait-${trait.id}`}
                        className="mt-2 border-l-2 border-accent pl-3 text-[13.5px] leading-[1.5] text-text"
                      >
                        {trait.detail}
                      </p>
                    )}
                  </div>
                </li>
              );
            })}
          </ul>
          <p className="mt-5 border-t-2 border-dashed border-border-subtle pt-3.5 font-mono text-[11px] uppercase tracking-[0.06em] text-muted">
            Un débrief de ce type après chaque simulation
          </p>
        </div>
      </div>
    </section>
  );
};
