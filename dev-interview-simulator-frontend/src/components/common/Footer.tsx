import React from 'react';
import { LogoMark } from './LogoMark';

interface Props {
  /** Pendant une simulation : aucun lien pour ne pas faire sortir du test. */
  minimal?: boolean;
  /** Ramène sur la landing quand l'ancre n'existe pas sur l'écran courant. */
  onNavigateHome?: () => void;
  onOpenPrivacy?: () => void;
}

interface FooterLink {
  label: string;
  target: string;
}

const PRODUCT_LINKS: readonly FooterLink[] = [
  { label: 'Comment ça marche', target: 'comment-ca-marche' },
  { label: 'Retours', target: 'retours' },
  { label: 'Questions fréquentes', target: 'faq' },
  { label: 'Tester mon niveau', target: 'tester-mon-niveau' },
];

const TRAINING_ITEMS: readonly string[] = [
  'QCM',
  'Code review',
  'Mises en situation',
  'Raisonnement séquentiel',
];

const CONTACT_EMAIL = 'layali.mario12@gmail.com';

const linkClass =
  'flex min-h-11 items-center text-[13px] text-nav-text hover:underline md:text-sm';

const Wordmark = () => (
  <span className="font-bold text-nav-text">
    Interview<span style={{ color: 'var(--color-wordmark-accent)' }}>Lab</span>
  </span>
);

const ColumnTitle = ({ id, children }: { id?: string; children: React.ReactNode }) => (
  <p id={id} className="font-mono text-[11px] uppercase tracking-[0.1em] text-nav-muted">
    {children}
  </p>
);

export const Footer: React.FC<Props> = ({ minimal = false, onNavigateHome, onOpenPrivacy }) => {
  const goToSection = (event: React.MouseEvent<HTMLAnchorElement>, target: string) => {
    event.preventDefault();
    const element = document.getElementById(target);
    if (!element) {
      onNavigateHome?.();
      return;
    }
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    element.scrollIntoView({
      behavior: reduceMotion ? 'auto' : 'smooth',
      block: 'start',
    });
  };

  if (minimal) {
    return (
      <footer className="mt-auto w-full border-t-2 border-border bg-nav px-4 py-3 text-nav-text sm:px-6">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-3">
          <span className="flex items-center gap-2 text-xs">
            <LogoMark size={16} />
            <Wordmark />
          </span>
          <p className="text-[11px] font-mono text-nav-muted">© 2026 Itlab.</p>
        </div>
      </footer>
    );
  }

  return (
    <footer className="mt-auto w-full border-t-2 border-border bg-nav px-4 pb-4 pt-6 text-nav-text sm:px-6 md:pb-5 md:pt-8">
      <div className="mx-auto grid max-w-7xl grid-cols-2 gap-x-5 gap-y-5 md:grid-cols-[1.4fr_1fr_1fr_1fr] md:gap-10">
        <div className="col-span-2 md:col-span-1">
          <div className="flex items-center gap-2">
            <LogoMark size={20} />
            <Wordmark />
          </div>
          <p className="mt-2 text-[14px] font-bold leading-tight md:mt-3 md:text-[15px]">
            La pratique avant la théorie.
          </p>
          <p className="mt-1.5 hidden max-w-[280px] text-[13px] leading-[1.5] text-nav-muted md:block">
            Simulation d'entretiens techniques pour les profils IT, du premier test à la progression.
          </p>
        </div>

        <nav aria-labelledby="footer-product" className="col-span-2 md:col-span-1">
          <ColumnTitle id="footer-product">Produit</ColumnTitle>
          <ul className="mt-1 grid grid-cols-2 gap-x-4 md:mt-2 md:flex md:flex-col">
            {PRODUCT_LINKS.map((link) => (
              <li key={link.target}>
                <a
                  href={`#${link.target}`}
                  onClick={(event) => goToSection(event, link.target)}
                  className={linkClass}
                >
                  {link.label}
                </a>
              </li>
            ))}
          </ul>
        </nav>

        <div className="hidden md:block">
          <ColumnTitle>Entraînement</ColumnTitle>
          <ul className="mt-2 flex flex-col">
            {TRAINING_ITEMS.map((item) => (
              <li
                key={item}
                className="flex min-h-11 items-center text-[13px] text-nav-muted md:text-sm"
              >
                {item}
              </li>
            ))}
          </ul>
        </div>

        <div className="col-span-2 md:col-span-1">
          <ColumnTitle>Informations</ColumnTitle>
          <ul className="mt-1 grid grid-cols-2 gap-x-4 md:mt-2 md:flex md:flex-col">
            <li>
              <button type="button" onClick={onOpenPrivacy} className={linkClass}>
                Confidentialité
              </button>
            </li>
            <li>
              <a href={`mailto:${CONTACT_EMAIL}`} className={linkClass}>
                Contact
              </a>
            </li>
          </ul>
        </div>
      </div>

      <div className="mx-auto mt-4 flex max-w-7xl items-center justify-between gap-3 border-t-2 border-border pt-3 text-[11px] font-mono text-nav-muted md:mt-7 md:pt-4">
        <p>© 2026 Itlab.</p>
        <p className="hidden md:block">Fait en France · Test sans inscription</p>
      </div>
    </footer>
  );
};
