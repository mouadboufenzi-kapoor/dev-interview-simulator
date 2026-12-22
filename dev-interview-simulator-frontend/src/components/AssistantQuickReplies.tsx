import type { AnimationEventHandler } from 'react';
import type { AssistantReply } from '../content/landing';

export type AssistantQuickRepliesVariant = 'grid' | 'compact';

interface AssistantQuickRepliesProps {
  replies: readonly AssistantReply[];
  onSelect: (reply: AssistantReply) => void;
  variant: AssistantQuickRepliesVariant;
  className?: string;
  onAnimationEnd?: AnimationEventHandler<HTMLDivElement>;
}

const containerClass = (variant: AssistantQuickRepliesVariant): string => {
  if (variant === 'grid') return 'flex flex-wrap gap-1.5 md:gap-2';
  return 'flex flex-wrap gap-1.5';
};

const itemClass = (variant: AssistantQuickRepliesVariant): string => {
  if (variant === 'grid') {
    return 'inline-flex min-h-8 w-auto shrink-0 items-center whitespace-nowrap rounded-full border-2 border-border bg-card px-2.5 text-[11.5px] font-semibold text-text shadow-[1px_1px_0_var(--color-shadow)] md:min-h-9 md:px-3 md:text-[12px]';
  }
  return 'inline-flex h-8 items-center whitespace-nowrap rounded-full border border-border/40 bg-card px-3 text-[12px] font-medium text-text transition-colors hover:border-accent hover:text-accent';
};

export const AssistantQuickReplies = ({
  replies,
  onSelect,
  variant,
  className,
  onAnimationEnd,
}: AssistantQuickRepliesProps) => (
  <div
    className={className ? `${containerClass(variant)} ${className}` : containerClass(variant)}
    onAnimationEnd={onAnimationEnd}
  >
    {replies.map((reply) => (
      <button
        key={reply.id}
        type="button"
        onClick={() => onSelect(reply)}
        className={itemClass(variant)}
      >
        {reply.question}
      </button>
    ))}
  </div>
);
