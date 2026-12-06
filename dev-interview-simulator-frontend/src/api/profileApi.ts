import { apiClient } from './client';
import type { DifficultyLevel } from '../types';

export interface Profile {
  id: number;
  code: string;
  name: string;
  description: string;
  allowedTypes?: string[];
  available: boolean;
  announced: boolean;
  displayOrder: number;
}

export interface ProfileLevel {
  profileId: number;
  code: string;
  name: string;
  level: DifficultyLevel;
}

export interface ProfileIntro {
  seen: boolean;
}

export const profileApi = {
  getProfiles: async (): Promise<Profile[]> => {
    const response = await apiClient.get<Profile[]>('/profiles');
    return response.data;
  },
  getActiveProfile: async (): Promise<Profile> => {
    const response = await apiClient.get<Profile>('/user/active-profile');
    return response.data;
  },
  updateActiveProfile: async (profileId: number): Promise<Profile> => {
    const response = await apiClient.patch<Profile>('/user/active-profile', { profileId });
    return response.data;
  },
  getProfileLevels: async (): Promise<ProfileLevel[]> => {
    const response = await apiClient.get<ProfileLevel[]>('/user/profile-levels');
    return response.data;
  },
  getProfileIntro: async (): Promise<ProfileIntro> => {
    const response = await apiClient.get<ProfileIntro>('/user/profile-intro');
    return response.data;
  },
  markProfileIntroSeen: async (): Promise<void> => {
    await apiClient.post('/user/profile-intro/seen');
  },
};
