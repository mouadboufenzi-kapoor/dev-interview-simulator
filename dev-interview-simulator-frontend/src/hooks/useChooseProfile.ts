import { createContext, useContext } from 'react';
import type { ActiveProfile } from '../api/activeProfile';

export type ChooseProfile = (profile: ActiveProfile) => Promise<ActiveProfile | null>;

export const StackChoiceContext = createContext<ChooseProfile>((profile) => Promise.resolve(profile));

export const useChooseProfile = (): ChooseProfile => useContext(StackChoiceContext);
