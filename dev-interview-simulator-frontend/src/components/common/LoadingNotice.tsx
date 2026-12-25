import { LaboboAvatar } from '../LaboboAvatar';

interface Props {
  message: string;
  detail?: string;
  overlay?: boolean;
}

export const LoadingNotice = ({ message, detail, overlay = false }: Props) => {
  const card = (
    <div
      role="status"
      aria-live="polite"
      className={`inline-flex flex-col items-center gap-5 bg-surface border-[0.5px] border-card-border rounded-2xl px-8 py-9 shadow-elevated${
        overlay ? ' w-full max-w-sm text-center' : ''
      }`}
    >
      <div className="relative flex h-24 w-24 items-center justify-center">
        <div className="app-splash-ring absolute inset-0 rounded-full" aria-hidden="true" />
        <div className="absolute inset-[5px] rounded-full bg-surface" aria-hidden="true" />
        <LaboboAvatar size={52} className="relative" />
      </div>
      <div className="space-y-1.5">
        <p className="labobo-thinking-text text-sm font-semibold md:text-base">{message}</p>
        {detail && <p className="text-xs text-muted">{detail}</p>}
      </div>
    </div>
  );

  if (!overlay) return card;

  return (
    <div
      role="dialog"
      aria-modal="true"
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-ink/25 backdrop-blur-[2px] animate-in fade-in duration-200"
    >
      {card}
    </div>
  );
};
