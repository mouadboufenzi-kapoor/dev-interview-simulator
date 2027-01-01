import { apiClient } from './client';

export interface AccountProfile {
  code: string;
  name: string;
  active: boolean;
}

export interface Account {
  username: string;
  email: string;
  pictureUrl: string | null;
  signInMethod: 'GOOGLE' | 'PASSWORD';
  memberSince: string | null;
  completedSimulations: number;
  profiles: AccountProfile[];
}

export const ACCOUNT_DELETION_WORD = 'SUPPRIMER';

export const accountApi = {
  get: async (): Promise<Account> => {
    const { data } = await apiClient.get<Account>('/user/account');
    return data;
  },

  delete: async (confirmation: string): Promise<void> => {
    await apiClient.delete('/user/account', { data: { confirmation } });
  },
};
