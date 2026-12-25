import type { AnimationEventHandler } from 'react';
import type { AssistantReply } from '../content/landing';

interface AssistantQuickRepliesProps {
  replies: readonly AssistantReply[];
  onSelect: (reply: AssistantReply) => void;
  className?: string;
  onAnimationEnd?: AnimationEventHandler<HTMLDivElement>;
}

const CONTAINER_CLASS = 'flex flex-wrap gap-1.5';

const ITEM_CLASS =
  'inline-flex h-8 items-center whitespace-nowrap rounded-full border border-border/40 bg-card px-3 text-[12px] font-medium text-text transition-colors hover:border-accent hover:text-accent';

export const AssistantQuickReplies = ({
  replies,
  onSelect,
  className,
  onAnimationEnd,
}: AssistantQuickRepliesProps) => (
  <div
    className={className ? `${CONTAINER_CLASS} ${className}` : CONTAINER_CLASS}
    onAnimationEnd={onAnimationEnd}
  >
    {replies.map((reply) => (
      <button key={reply.id} type="button" onClick={() => onSelect(reply)} className={ITEM_CLASS}>
        {reply.question}
      </button>
    ))}
  </div>
);
