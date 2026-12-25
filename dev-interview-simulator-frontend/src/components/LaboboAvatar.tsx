export type Gaze = { x: number; y: number };

type LaboboAvatarProps = {
  size: number;
  gaze?: Gaze;
  className?: string;
  asleep?: boolean;
};

const PUPIL_RANGE_X = 3;
const PUPIL_RANGE_Y = 2.5;
const CENTER_GAZE: Gaze = { x: 0, y: 0 };

export const LaboboAvatar = ({ size, gaze = CENTER_GAZE, className = '', asleep = false }: LaboboAvatarProps) => {
  const pupilShift = `translate(${gaze.x * PUPIL_RANGE_X}px, ${gaze.y * PUPIL_RANGE_Y}px)`;

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 64 64"
      aria-hidden="true"
      className={`labobo-avatar ${asleep ? 'labobo-asleep' : ''} ${className}`}
    >
      <g className="labobo-antenna">
        <line x1="32" y1="5" x2="32" y2="13" stroke="var(--color-border)" strokeWidth="3" strokeLinecap="round" />
        <circle cx="32" cy="5" r="4" fill="var(--color-accent)" stroke="var(--color-border)" strokeWidth="2.5" />
      </g>
      <rect x="2.5" y="27" width="7" height="13" rx="2.5" fill="var(--color-accent)" stroke="var(--color-border)" strokeWidth="2.5" />
      <rect x="54.5" y="27" width="7" height="13" rx="2.5" fill="var(--color-accent)" stroke="var(--color-border)" strokeWidth="2.5" />
      <rect x="8" y="13" width="48" height="42" rx="15" fill="var(--color-brand)" stroke="var(--color-border)" strokeWidth="3" />
      <rect x="14" y="20" width="36" height="27" rx="10" fill="var(--color-card)" stroke="var(--color-border)" strokeWidth="2.5" />
      {asleep ? (
        <g>
          <path d="M20.5 33 Q25 36.5 29.5 33" fill="none" stroke="var(--color-border)" strokeWidth="2.5" strokeLinecap="round" />
          <path d="M34.5 33 Q39 36.5 43.5 33" fill="none" stroke="var(--color-border)" strokeWidth="2.5" strokeLinecap="round" />
        </g>
      ) : (
        <g className="labobo-eyes">
          <g className="labobo-pupils" style={{ transform: pupilShift }}>
            <ellipse cx="25" cy="32" rx="4.5" ry="5.5" fill="var(--color-border)" />
            <ellipse cx="39" cy="32" rx="4.5" ry="5.5" fill="var(--color-border)" />
            <circle cx="26.5" cy="30" r="1.5" fill="var(--color-card)" />
            <circle cx="40.5" cy="30" r="1.5" fill="var(--color-card)" />
          </g>
        </g>
      )}
      {asleep ? (
        <ellipse cx="32" cy="42" rx="2.2" ry="1.8" fill="none" stroke="var(--color-border)" strokeWidth="2" />
      ) : (
        <path d="M28 41 Q32 44 36 41" fill="none" stroke="var(--color-border)" strokeWidth="2.5" strokeLinecap="round" />
      )}
    </svg>
  );
};
