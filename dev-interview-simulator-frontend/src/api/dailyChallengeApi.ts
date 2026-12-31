import type { DifficultyLevel } from '../types';
import { apiClient } from './client';

export type DailyChallengeState = 'QUESTION' | 'ANSWERED' | 'EMPTY';
export type DailyChallengeReason = 'WEAK_POINT' | 'DISCOVERY' | 'MASTERED' | 'RANDOM';

export interface DailyChallengeOption {
  id: number;
  content: string;
}

export interface DailyChallenge {
  state: DailyChallengeState;
  dailyChallengeId: number | null;
  reason: DailyChallengeReason | null;
  profileId: number | null;
  categoryId: number | null;
  categoryName: string | null;
  difficulty: DifficultyLevel | null;
  streak: number;
  week: boolean[];
  todayIndex: number;
  question: {
    context: string | null;
    question: string;
    codeSnippet: string | null;
    codeLanguage: string | null;
    options: DailyChallengeOption[];
  } | null;
  result: {
    selectedOptionId: number;
    correctOptionId: number | null;
    correct: boolean;
    laboboLine: string;
  } | null;
}

export const dailyChallengeApi = {
  today: async (): Promise<DailyChallenge> => {
    const { data } = await apiClient.get<DailyChallenge>('/assistant/daily-challenge');
    return data;
  },
  answer: async (dailyChallengeId: number, optionId: number): Promise<DailyChallenge> => {
    const { data } = await apiClient.post<DailyChallenge>('/assistant/daily-challenge/answer', {
      dailyChallengeId,
      optionId,
    });
    return data;
  },
};
