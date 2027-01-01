import type { ReactNode } from 'react';

const ACCENT = 'var(--color-accent)';

const DRAWINGS: Record<string, ReactNode> = {
  DEVELOPER: (
    <>
      <rect x="3" y="4" width="18" height="16" />
      <path d="M3 8h18" />
      <path d="M8.5 12 6.5 14.5 8.5 17" />
      <path d="M15.5 12 17.5 14.5 15.5 17" />
      <path d="M13 11.5 11 17.5" stroke={ACCENT} />
    </>
  ),
  DEVOPS_CLOUD: (
    <>
      <path d="M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z" />
      <path d="M12 17v-6" stroke={ACCENT} />
      <path d="M9.5 13.5 12 11l2.5 2.5" stroke={ACCENT} />
    </>
  ),
  CYBERSECURITY: (
    <>
      <path d="M12 3 20 6v6c0 4.5-3.4 7.9-8 9-4.6-1.1-8-4.5-8-9V6Z" />
      <circle cx="12" cy="11" r="2.2" fill={ACCENT} stroke="none" />
      <path d="M12 12.5v3.5" stroke={ACCENT} strokeWidth={2.6} />
    </>
  ),
  DATA_SCIENCE: (
    <>
      <path d="M4 4v16h16" />
      <path d="M8.5 17v-3M12.5 17v-5M16.5 17v-4" />
      <path d="M7.5 10.5 11 7.5l3 2 4.5-4" stroke={ACCENT} />
      <circle cx="18.5" cy="5.5" r="1.4" fill={ACCENT} stroke="none" />
    </>
  ),
  IT_PROJECT_MANAGER: (
    <>
      <path d="M4 3v18" />
      <rect x="6.5" y="5" width="8" height="3" />
      <rect x="9.5" y="10.5" width="10" height="3" fill={ACCENT} stroke={ACCENT} />
      <rect x="7.5" y="16" width="6" height="3" />
    </>
  ),
  AI_ENGINEER: (
    <>
      <rect x="6" y="6" width="12" height="12" />
      <path d="M9.5 3v3M14.5 3v3M9.5 18v3M14.5 18v3M3 9.5h3M3 14.5h3M18 9.5h3M18 14.5h3" />
      <path d="M12 8.3l1.1 2.6 2.6 1.1-2.6 1.1-1.1 2.6-1.1-2.6-2.6-1.1 2.6-1.1Z" fill={ACCENT} stroke="none" />
    </>
  ),
};

const GENERIC: ReactNode = (
  <>
    <path d="M12 3 21 8l-9 5-9-5Z" />
    <path d="M3 13l9 5 9-5" stroke={ACCENT} />
  </>
);

const drawingFor = (code: string) =>
  DRAWINGS[code] ?? (code.startsWith('DEVELOPER') ? DRAWINGS.DEVELOPER : GENERIC);

interface Props {
  code: string;
  size?: number;
  className?: string;
}

export const ProfileIcon = ({ code, size = 22, className = '' }: Props) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth={2}
    strokeLinecap="square"
    strokeLinejoin="miter"
    aria-hidden="true"
    className={className}
  >
    {drawingFor(code)}
  </svg>
);
