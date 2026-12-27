import { useRef } from 'react';
import { createPortal } from 'react-dom';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { backdropAnimation, panelAnimation, usePresence } from '../hooks/usePresence';
import { Button } from './common/Button';
import { LaboboAvatar } from './LaboboAvatar';

interface Props {
  open: boolean;
  onClose: () => void;
  onTalk: () => void;
}

export const LaboboIntroModal = ({ open, onClose, onTalk }: Props) => {
  const panelRef = useRef<HTMLDivElement | null>(null);
  useFocusTrap(panelRef, open, onClose);
  const { mounted, leaving } = usePresence(open);

  if (!mounted) return null;

  return createPortal(
    <div
      className={`fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4 ${backdropAnimation(leaving)}`}
      onClick={onClose}
    >
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="labobo-intro-title"
        tabIndex={-1}
        onClick={(event) => event.stopPropagation()}
        className={`w-full max-w-md rounded-xl border-2 border-border bg-surface p-5 shadow-2xl ${panelAnimation(leaving)}`}
      >
        <div className="flex items-center gap-3">
          <span className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full border-2 border-border bg-card">
            <LaboboAvatar size={46} />
          </span>
          <h2 id="labobo-intro-title" className="font-serif text-xl font-bold text-ink">
            Nouveau : Coach Labobo
          </h2>
        </div>
        <p className="mt-3 text-sm text-ink-secondary">
          Labobo est ton guide sur InterviewLab. Il connaît tes résultats : demande-lui de
          t’expliquer tes erreurs, de te dire quoi travailler en priorité ou de te préparer un plan
          jour par jour avant ton entretien. Tu le trouves en bas à droite de l’écran.
        </p>
        <div className="mt-5 flex justify-end gap-2">
          <Button type="button" variant="secondary" onClick={onClose}>
            Plus tard
          </Button>
          <Button type="button" variant="primary" onClick={onTalk}>
            Parler à Labobo
          </Button>
        </div>
      </div>
    </div>,
    document.body
  );
};
