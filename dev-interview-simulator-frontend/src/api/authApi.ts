import { apiClient } from './client';
import { clearStoredAuth } from './authStorage';
import { clearGuestSimulations, readGuestSimulationTokens } from './guestSimulations';
import { DEFAULT_PROFILE_CODE, readStoredProfileCode } from './activeProfile';
import { simulationApi } from './simulationApi';

export interface LoginRequest {
  usernameOrEmail: string;
  password: string;
}

export interface RegisterRequest {
  username: string;
  email: string;
  password: string;
}

export interface AuthResponse {
  token: string;
  userId: number;
  username: string;
  email: string;
  role: string;
  /** Nom du profil actif (squelette multiprofil) — null/absent = aucun profil. */
  profile?: string | null;
  /** Mis à jour par le backend : true si le compte vient d'être créé. */
  newUser?: boolean;
}

const persistAuth = (authResponse: AuthResponse) => {
  localStorage.setItem('jwt_token', authResponse.token);
  localStorage.setItem('user', JSON.stringify(authResponse));
};

const claimGuestSimulations = async () => {
  const profileCode = readStoredProfileCode() ?? DEFAULT_PROFILE_CODE;
  const tokens = readGuestSimulationTokens(profileCode).slice(-50);
  if (tokens.length === 0) return;
  try {
    await simulationApi.claimSimulations(tokens);
    clearGuestSimulations(profileCode);
  } catch (error) {
    console.error('Rattachement des simulations invité impossible', error);
  }
};

const persistAuthAndClaim = async (authResponse: AuthResponse) => {
  persistAuth(authResponse);
  await claimGuestSimulations();
};

const normalizeAuthResponse = (response: unknown): AuthResponse => {
  if (!response || typeof response !== 'object') {
    throw new Error('Réponse d’authentification invalide.');
  }

  const data = response as Record<string, unknown>;
  const token = typeof data.token === 'string' ? data.token.trim() : '';
  const username = typeof data.username === 'string' ? data.username.trim() : '';
  const email = typeof data.email === 'string' ? data.email.trim() : '';
  const role = typeof data.role === 'string' ? data.role.trim() : '';
  const rawUserId = data.userId ?? data.id;
  const userId = typeof rawUserId === 'number'
    ? rawUserId
    : typeof rawUserId === 'string' && rawUserId.trim() !== ''
      ? Number(rawUserId)
      : NaN;

  if (!token || !username || !email || !role) {
    throw new Error('Réponse d’authentification invalide.');
  }

  // Squelette multiprofil : le backend renvoie activeProfile (nom affiché du
  // profil actif) — null tant qu'aucun profil n'est rattaché. Optionnel : son
  // absence ne doit jamais casser la normalisation.
  const activeProfile = typeof data.activeProfile === 'string' && data.activeProfile.trim() !== ''
    ? data.activeProfile.trim()
    : null;

  return {
    token,
    userId: Number.isFinite(userId) && userId > 0 ? userId : 0,
    username,
    email,
    role,
    profile: activeProfile,
  };
};

export const authApi = {
  login: async (request: LoginRequest): Promise<AuthResponse> => {
    clearStoredAuth();
    const response = await apiClient.post<AuthResponse>('/auth/login', request);
    let authResponse: AuthResponse;
    try {
      authResponse = normalizeAuthResponse(response.data);
    } catch (error) {
      clearStoredAuth();
      throw error;
    }
    await persistAuthAndClaim(authResponse);
    return authResponse;
  },
  
  register: async (request: RegisterRequest): Promise<AuthResponse> => {
    clearStoredAuth();
    const response = await apiClient.post<AuthResponse>('/auth/register', request);
    let authResponse: AuthResponse;
    try {
      authResponse = normalizeAuthResponse(response.data);
    } catch (error) {
      clearStoredAuth();
      throw error;
    }
    await persistAuthAndClaim(authResponse);
    return authResponse;
  },
  
  /**
   * Connexion/inscription via Google : le ID token GIS est envoyé au backend
   * qui le vérifie puis renvoie le même AuthResponse qu'un login classique.
   */
  google: async (idToken: string): Promise<AuthResponse> => {
    clearStoredAuth();
    const response = await apiClient.post<AuthResponse>('/auth/google', { idToken });
    let authResponse: AuthResponse;
    try {
      authResponse = normalizeAuthResponse(response.data);
    } catch (error) {
      clearStoredAuth();
      throw error;
    }
    await persistAuthAndClaim(authResponse);
    return authResponse;
  },

  logout: () => {
    clearStoredAuth();
  }
};
