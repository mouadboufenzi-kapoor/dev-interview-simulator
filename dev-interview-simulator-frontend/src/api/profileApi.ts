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
  parentProfileId?: number | null;
  stackName?: string | null;
  stackFramework?: string | null;
  stacks?: ProfileStack[];
}

export interface ProfileStack {
  id: number;
  code: string;
  name: string;
  stackName: string | null;
  stackFramework: string | null;
  available: boolean;
  allowedTypes?: string[];
}

export const isTopLevelProfile = (profile: { parentProfileId?: number | null }): boolean =>
  profile.parentProfileId == null;

export const flattenProfiles = (profiles: Profile[]): Profile[] =>
  profiles.flatMap((profile) => [
    profile,
    ...(profile.stacks ?? []).map((stack): Profile => ({
      id: stack.id,
      code: stack.code,
      name: stack.name,
      description: profile.description,
      allowedTypes: stack.allowedTypes?.length ? stack.allowedTypes : ['SITUATIONAL_QCM'],
      available: stack.available,
      announced: false,
      displayOrder: profile.displayOrder,
      parentProfileId: profile.id,
      stackName: stack.stackName,
      stackFramework: stack.stackFramework,
    })),
  ]);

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
    return flattenProfiles(response.data);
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
