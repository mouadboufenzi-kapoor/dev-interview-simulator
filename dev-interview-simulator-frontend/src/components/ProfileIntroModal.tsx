import { useRef } from 'react';
import { createPortal } from 'react-dom';
import { useFocusTrap } from '../hooks/useFocusTrap';
import { backdropAnimation, panelAnimation, usePresence } from '../hooks/usePresence';
import { Button } from './common/Button';

interface Props {
  open: boolean;
  onClose: () => void;
}

export const ProfileIntroModal = ({ open, onClose }: Props) => {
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
        aria-labelledby="profile-intro-title"
        tabIndex={-1}
        onClick={(event) => event.stopPropagation()}
        className={`w-full max-w-md rounded-xl border-2 border-border bg-surface p-5 shadow-2xl ${panelAnimation(leaving)}`}
      >
        <h2 id="profile-intro-title" className="font-serif text-xl font-bold text-ink">
          Nouveau : plusieurs profils
        </h2>
        <p className="mt-3 text-sm text-ink-secondary">
          Tu peux maintenant t’entraîner sur d’autres profils. Ton niveau Développeur est conservé : rien
          ne change pour ce que tu as déjà fait. Tu peux changer de profil à tout moment depuis ton
          tableau de bord.
        </p>
        <div className="mt-5 flex justify-end">
          <Button type="button" variant="primary" onClick={onClose}>
            Compris
          </Button>
        </div>
      </div>
    </div>,
    document.body
  );
};
