import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { MessageCircle, Send, X } from 'lucide-react';
import {
  ASSISTANT_FALLBACK,
  ASSISTANT_REPLIES,
  ASSISTANT_WELCOME,
} from '../content/landing';

interface Message {
  id: number;
  from: 'user' | 'assistant';
  text: string;
}

export const AssistantWidget = () => {
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<Message[]>([]);
  const [draft, setDraft] = useState('');
  const bubbleRef = useRef<HTMLButtonElement | null>(null);
  const panelRef = useRef<HTMLDivElement | null>(null);
  const nextId = useRef(0);

  const push = (from: Message['from'], text: string) => {
    setMessages((current) => [...current, { id: nextId.current++, from, text }]);
  };

  // À l'ouverture, le focus entre dans le panneau (non modal : pas de piège de focus).
  useEffect(() => {
    if (open) panelRef.current?.focus({ preventScroll: true });
  }, [open]);

  const closePanel = () => {
    setOpen(false);
    bubbleRef.current?.focus({ preventScroll: true });
  };

  const answer = (question: string, reply: string) => {
    push('user', question);
    push('assistant', reply);
  };

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    const trimmed = draft.trim();
    if (!trimmed) return;
    answer(trimmed, ASSISTANT_FALLBACK);
    setDraft('');
  };

  // Portail vers body : sinon un ancêtre transformé (page animée) sert de
  // repère au position: fixed et le widget défile avec le contenu.
  return createPortal(
    <>
      <button
        ref={bubbleRef}
        type="button"
        onClick={() => setOpen((current) => !current)}
        aria-label="Ouvrir l'assistant"
        aria-expanded={open}
        className="assistant-bubble fixed bottom-[68px] -right-5 z-40 flex h-[58px] w-[58px] items-center justify-center rounded-full border-2 border-border bg-brand text-card shadow-[3px_3px_0_var(--color-accent)] motion-reduce:animate-none md:right-8 md:animate-none"
      >
        <MessageCircle
          size={26}
          strokeWidth={2}
          aria-hidden="true"
          className="-translate-x-1 md:translate-x-0"
        />
        <span
          aria-hidden="true"
          className="absolute right-[24px] top-1.5 h-[12px] w-[12px] rounded-full border-2 border-card bg-accent md:right-1 md:top-1 md:h-[14px] md:w-[14px]"
        />
      </button>

      {open && (
        <div
          aria-hidden="true"
          className="assistant-backdrop pointer-events-none fixed inset-0 z-[35] bg-black/5 backdrop-blur-[2px] md:hidden"
        />
      )}

      {open && (
        <div
          ref={panelRef}
          role="dialog"
          aria-label="Assistant InterviewLab"
          tabIndex={-1}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              event.preventDefault();
              closePanel();
            }
          }}
          className="assistant-panel fixed bottom-[138px] left-4 right-4 z-40 flex max-h-[70vh] flex-col overflow-hidden rounded-[8px] border-2 border-border bg-card shadow-[6px_6px_0_var(--color-accent)] md:bottom-[102px] md:left-auto md:right-8 md:w-[360px]"
        >
          <div className="flex items-center justify-between gap-3 border-b-2 border-border bg-nav px-3.5 py-2 text-nav-text md:px-4 md:py-2.5">
            <h2 className="text-[14px] font-bold md:text-[16px]">Assistant InterviewLab</h2>
            <button
              type="button"
              onClick={closePanel}
              aria-label="Fermer l'assistant"
              className="relative flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-transparent text-nav-text transition-colors before:absolute before:-inset-1.5 before:content-[''] hover:bg-black/10"
            >
              <X size={16} strokeWidth={2.5} aria-hidden="true" />
            </button>
          </div>

          <div className="min-h-0 flex-1 overflow-y-auto px-3 py-2.5 md:max-h-[320px] md:flex-none md:px-4 md:py-3" aria-live="polite">
            <p className="rounded-[8px] border-2 border-border bg-selected p-2.5 text-[13px] leading-[1.5] text-text md:p-3 md:text-[14px]">
              {ASSISTANT_WELCOME}
            </p>
            <div className="mt-2.5 flex flex-col gap-1.5 md:mt-3 md:gap-2">
              {messages.map((message) => (
                <p
                  key={message.id}
                  className={
                    message.from === 'user'
                      ? 'ml-auto max-w-[85%] rounded-[8px] border-2 border-border bg-brand px-2.5 py-1.5 text-[13px] leading-[1.5] text-card md:px-3 md:py-2 md:text-[14px]'
                      : 'max-w-[90%] rounded-[8px] border-2 border-border bg-selected p-2.5 text-[13px] leading-[1.5] text-text md:p-3 md:text-[14px]'
                  }
                >
                  {message.text}
                </p>
              ))}
            </div>
            <div className="mt-2.5 flex flex-wrap gap-1.5 md:mt-3 md:gap-2">
              {ASSISTANT_REPLIES.map((reply) => (
                <button
                  key={reply.id}
                  type="button"
                  onClick={() => answer(reply.question, reply.answer)}
                  className="inline-flex min-h-8 w-auto items-center whitespace-nowrap rounded-full border-2 border-border bg-card px-2.5 text-[11.5px] font-semibold text-text shadow-[1px_1px_0_var(--color-shadow)] md:min-h-9 md:px-3 md:text-[12px]"
                >
                  {reply.question}
                </button>
              ))}
            </div>
          </div>

          <form
            onSubmit={handleSubmit}
            className="flex items-center gap-2 border-t-2 border-border p-2.5 md:p-3"
          >
            <input
              type="text"
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              placeholder="Écris ta question…"
              aria-label="Écris ta question"
              className="min-h-11 w-full min-w-0 flex-1 rounded border-2 border-border bg-card px-2.5 text-[13px] text-text md:px-3 md:text-[14px]"
            />
            <button
              type="submit"
              aria-label="Envoyer la question"
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded border-2 border-border bg-accent text-card shadow-[2px_2px_0_var(--color-shadow)] md:h-12 md:w-12"
            >
              <Send size={18} strokeWidth={2} aria-hidden="true" className="md:h-5 md:w-5" />
            </button>
          </form>
        </div>
      )}
    </>,
    document.body
  );
};
