import { ArrowLeft } from 'lucide-react';

interface Props {
  onClick: () => void;
  className?: string;
  touchTargetMobile?: boolean;
}

export const BackButton = ({
  onClick,
  className = '',
  touchTargetMobile = false,
}: Props) => (
  <button
    type="button"
    onClick={onClick}
    aria-label="Retour à la page principale"
    title="Retour à la page principale"
    className={`inline-flex ${
      touchTargetMobile ? 'h-11 w-11 md:h-7 md:w-7 lg:h-10 lg:w-10' : 'h-7 w-7 lg:h-10 lg:w-10'
    } flex-shrink-0 items-center justify-center rounded text-ink transition-colors hover:bg-canvas-subtle focus-visible:ring-2 focus-visible:ring-brand focus-visible:ring-offset-2 focus-visible:ring-offset-bg lg:rounded-lg ${className}`}
  >
    <ArrowLeft className="h-4 w-4 lg:h-5 lg:w-5" aria-hidden="true" />
  </button>
);
