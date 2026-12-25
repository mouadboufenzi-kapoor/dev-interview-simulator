import type { ReactNode } from 'react';
import { usePresence } from '../../hooks/usePresence';

interface Props {
  open: boolean;
  children: (leaving: boolean) => ReactNode;
}

export const PopupPresence = ({ open, children }: Props) => {
  const { mounted, leaving } = usePresence(open);
  return mounted ? <>{children(leaving)}</> : null;
};
