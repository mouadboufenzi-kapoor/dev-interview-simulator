import { apiClient } from './client';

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
};
