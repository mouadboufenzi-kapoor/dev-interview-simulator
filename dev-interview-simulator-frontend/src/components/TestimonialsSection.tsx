import { useRef, useState } from 'react';
import type { KeyboardEvent } from 'react';
import { User } from 'lucide-react';
import { TESTIMONIALS, TESTIMONIAL_PLACEHOLDER } from '../content/landing';

const isPublished = (testimonial: (typeof TESTIMONIALS)[number]) =>
  [testimonial.text, testimonial.firstName, testimonial.role].every(
    (value) => value.trim().length > 0 && !value.includes(TESTIMONIAL_PLACEHOLDER)
  );

// Écart entre deux diapositives (mesuré, pas deviné) : sert au calcul de l'index.
const getSlideStep = (element: HTMLUListElement): number => {
  const first = element.children[0];
  const second = element.children[1];
  if (first instanceof HTMLElement && second instanceof HTMLElement) {
    const step = second.offsetLeft - first.offsetLeft;
    if (step > 0) return step;
  }
  return element.clientWidth;
};

export const TestimonialsSection = () => {
  const testimonials = TESTIMONIALS.filter(isPublished);
  const [index, setIndex] = useState(0);
  const scrollRef = useRef<HTMLUListElement | null>(null);

  if (testimonials.length === 0) return null;

  const goTo = (nextIndex: number) => {
    const element = scrollRef.current;
    if (!element) return;
    const clamped = Math.max(0, Math.min(testimonials.length - 1, nextIndex));
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    element.scrollTo({
      left: clamped * getSlideStep(element),
      behavior: reduceMotion ? 'auto' : 'smooth',
    });
  };

  const handleScroll = () => {
    const element = scrollRef.current;
    if (!element || element.clientWidth === 0) return;
    const nextIndex = Math.round(element.scrollLeft / getSlideStep(element));
    setIndex(Math.max(0, Math.min(testimonials.length - 1, nextIndex)));
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLUListElement>) => {
    if (event.target !== event.currentTarget) return;
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      goTo(index - 1);
    } else if (event.key === 'ArrowRight') {
      event.preventDefault();
      goTo(index + 1);
    }
  };

  return (
    <section
      id="retours"
      aria-labelledby="testimonials-title"
      className="scroll-mt-20 text-left pb-10 md:pb-14"
    >
      <p className="font-mono text-[12px] uppercase tracking-[0.1em] text-[#52647a] dark:text-muted">
        Retours
      </p>
      <h2
        id="testimonials-title"
        className="mt-3.5 text-[24px] font-bold leading-tight text-text md:text-[30px]"
      >
        Ce qu'en disent les premiers utilisateurs
      </h2>
      <ul
        ref={scrollRef}
        role="group"
        aria-roledescription="carrousel"
        aria-label="Avis des premiers utilisateurs"
        tabIndex={0}
        onKeyDown={handleKeyDown}
        onScroll={handleScroll}
        className="mt-6 flex snap-x snap-mandatory gap-3 overflow-x-auto overscroll-x-contain p-[2px] [scrollbar-width:none] motion-safe:scroll-smooth [&::-webkit-scrollbar]:hidden md:grid md:gap-5 md:overflow-visible md:p-0 md:[grid-template-columns:repeat(auto-fit,minmax(260px,1fr))]"
      >
        {testimonials.map((testimonial, position) => (
          <li
            key={testimonial.id}
            className="w-full shrink-0 snap-center rounded-[6px] border-2 border-border bg-card p-4 shadow-elevated md:w-auto md:shrink md:p-[22px]"
          >
            <p className="text-[16px] leading-[1.55] text-text md:text-[17px]">
              <span aria-hidden="true" className="block font-serif text-[48px] leading-[0.8] text-accent">
                «
              </span>
              {testimonial.text}
            </p>
            <div className="mt-4 flex items-center gap-3">
              <span
                aria-hidden="true"
                className="flex h-[46px] w-[46px] shrink-0 items-center justify-center rounded-full border-2 border-border bg-avatar-bg text-avatar-text"
              >
                <User size={22} strokeWidth={2} />
              </span>
              <span className="min-w-0">
                <span className="block text-[15px] font-bold text-text">
                  {testimonial.firstName}
                </span>
                <span className="block text-[13px] text-muted">{testimonial.role}</span>
              </span>
            </div>
          </li>
        ))}
      </ul>
      {testimonials.length > 1 && (
        <div className="mt-4 flex items-center justify-center gap-2 md:hidden" aria-hidden="true">
          {testimonials.map((testimonial, position) => (
            <span
              key={testimonial.id}
              className={`h-[9px] w-[9px] rounded-full border-2 border-border transition-colors duration-300 ${
                position === index ? 'bg-text' : 'bg-card'
              }`}
            />
          ))}
        </div>
      )}
    </section>
  );
};
