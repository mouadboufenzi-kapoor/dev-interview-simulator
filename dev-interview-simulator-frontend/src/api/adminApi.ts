import { apiClient  } from './client'; 
import type { Category, ChallengeType, DifficultyLevel } from '../types';

export type GenerationDifficulty = 'JUNIOR' | 'INTERMEDIATE' | 'ADVANCED';

export interface GenerationRequest {
  profileIds?: number[];
  categoryIds?: number[];
  skillIds?: number[];
  difficulty: GenerationDifficulty;
  type: ChallengeType;
  count: number;
  instructions?: string;
  provider?: string;
  model?: string;
}

export interface GenerationProviderOption {
  id: string;
  label: string;
  configured: boolean;
  defaultProvider: boolean;
  models: string[];
}

export interface GenerationOptions {
  defaultProvider: string;
  providers: GenerationProviderOption[];
}

export interface AssistedPromptRequest {
  profileIds?: number[];
  categoryIds?: number[];
  skillIds?: number[];
  difficulty: GenerationDifficulty;
  type: ChallengeType;
  count: number;
  instructions?: string;
}

export interface AssistedQuestionPreview {
  index: number;
  title: string | null;
  status: 'VALID' | 'DUPLICATE' | 'ERROR';
  reason?: string;
  type?: string;
  difficulty?: string;
  profiles: string[];
  categories: string[];
}

export interface AssistedAnalysis {
  total: number;
  valid: number;
  duplicates: number;
  errors: number;
  warnings: string[];
  byType: Record<string, number>;
  byDifficulty: Record<string, number>;
  byProfile: Record<string, number>;
  byCategory: Record<string, number>;
  questions: AssistedQuestionPreview[];
}

export interface GenerationReport {
  dryRun: boolean;
  planned: { created: number; updated: number };
  executed: { created: number; updated: number };
  duplicates: Array<{
    index: number;
    externalIdOrTitle: string;
    existingId: number;
    existingTitle: string;
  }>;
  errors: Array<{
    index: number;
    externalIdOrTitle: string;
    reason: string;
  }>;
  warnings: Array<{
    index: number;
    externalIdOrTitle: string;
    message: string;
  }>;
}

export interface AdminChallengeOptionRequest {
  id?: number;
  content: string;
  correct: boolean;
  severity?: string;
  explanation?: string;
  displayOrder: number;
}

export interface AdminChallengeRequest {
  title: string;
  type: ChallengeType;
  difficulty: string;
  selectionType: string;
  context?: string;
  question: string;
  codeSnippet?: string;
  codeLanguage?: string;
  revealedInformation?: string;
  tradeoff?: string;
  scenarioId?: number;
  stepOrder?: number;
  explanation?: string;
  estimatedTimeSeconds?: number;
  points: number;
  categoryIds: number[];
  skillIds: number[];
  profileIds: number[];
  options: AdminChallengeOptionRequest[];
}

export interface AdminChallengeResponse {
  id: number;
  title: string;
  type: ChallengeType;
  difficulty: string;
  selectionType: string;
  status: string;
  context?: string;
  question: string;
  codeSnippet?: string;
  codeLanguage?: string;
  revealedInformation?: string;
  tradeoff?: string;
  scenarioId?: number | null;
  stepOrder?: number | null;
  explanation?: string;
  estimatedTimeSeconds?: number;
  points: number;
  categoryIds?: number[];
  skillIds?: number[];
  profileIds?: number[];
  options: AdminChallengeOptionRequest[];
}

export interface AdminStats {
  totalChallenges: number;
  challengesDraft: number;
  challengesValidated: number;
  challengesArchived: number;
  challengesByType: Record<string, number>;
  totalProfiles: number;
  activeProfiles: number;
  totalScenarios: number;
  activeScenarios: number;
  totalSimulations: number;
  completedSimulations: number;
  inProgressSimulations: number;
  totalUsers: number;
  newUsersLast7Days: number;
  newUsersLast30Days: number;
  abandonedSimulations: number;
  completionRate: number | null;
  averageSimulationsPerActiveUser: number | null;
  placementSimulations: number;
  placementCompleted: number;
  guestPlacementSimulations: number;
  byProfile: AdminProfileStats[];
}

export interface AdminProfileStats {
  profileId: number;
  profileCode: string;
  profileName: string;
  totalChallenges: number;
  challengesDraft: number;
  challengesValidated: number;
  challengesArchived: number;
  totalSimulations: number;
  completedSimulations: number;
  inProgressSimulations: number;
  abandonedSimulations: number;
  placementSimulations: number;
}

export interface AdminUser {
  id: number;
  username: string;
  email: string;
  role: 'USER' | 'ADMIN';
  enabled: boolean;
  createdAt: string;
}

export const adminUserApi = {
  search: async (params: { search?: string; page?: number; size?: number } = {}): Promise<Page<AdminUser>> => {
    const { data } = await apiClient.get('/admin/users', { params });
    return data;
  }
};

export interface CoverageProfileOption {
  id: number;
  code: string;
  name: string;
  allowedTypes: ChallengeType[];
}

export interface CoverageTaxonomyOption {
  id: number;
  name: string;
}

export interface CoverageOptions {
  profiles: CoverageProfileOption[];
  types: ChallengeType[];
  difficulties: DifficultyLevel[];
  categories: CoverageTaxonomyOption[];
  skills: CoverageTaxonomyOption[];
}

export interface CoverageCell {
  profileId: number;
  profileName: string;
  difficulty: DifficultyLevel;
  type: ChallengeType;
  taxonomyId: number;
  taxonomyName: string;
  count: number;
}

export interface CoveragePosition {
  displayOrder: number;
  difficulty: DifficultyLevel;
  category: string;
  count: number;
  sameTypeCount: number;
}

export interface CoverageReport {
  cells: CoverageCell[];
  threshold: number;
  positions: CoveragePosition[];
}

export interface CoverageSummaryRow {
  profileId: number;
  profileCode: string;
  profileName: string;
  difficulty: DifficultyLevel;
  contentCount: number;
}

export interface CoverageContentItem {
  id: number;
  title: string;
  question: string | null;
  type: ChallengeType;
  difficulty: DifficultyLevel;
  stepOrder: number | null;
  scenarioId: number | null;
  scenarioTitle: string | null;
  stepCount: number;
}

export const coverageApi = {
  getOptions: async (): Promise<CoverageOptions> => {
    const { data } = await apiClient.get('/admin/coverage/options');
    return data;
  },
  getSummary: async (): Promise<{ rows: CoverageSummaryRow[] }> => {
    const { data } = await apiClient.get('/admin/coverage/summary');
    return data;
  },
  getCoverage: async (params: {
    profileId?: number;
    difficulty?: DifficultyLevel;
    type?: ChallengeType;
    dimension: 'CATEGORY' | 'SKILL';
  }): Promise<CoverageReport> => {
    const { data } = await apiClient.get('/admin/coverage', { params });
    return data;
  },
  getDetails: async (params: {
    profileId: number;
    difficulty: DifficultyLevel;
    type: ChallengeType;
    dimension: 'CATEGORY' | 'SKILL';
    taxonomyId: number;
    page?: number;
    size?: number;
  }): Promise<Page<CoverageContentItem>> => {
    const { data } = await apiClient.get('/admin/coverage/details', { params });
    return data;
  },
  getScenarioSteps: async (scenarioId: number, params: {
    profileId: number;
    difficulty: DifficultyLevel;
    page?: number;
    size?: number;
  }): Promise<Page<CoverageContentItem>> => {
    const { data } = await apiClient.get(`/admin/coverage/scenarios/${scenarioId}/steps`, { params });
    return data;
  },
};

export const statsApi = {
  getStats: async (): Promise<AdminStats> => {
    const { data } = await apiClient.get('/admin/stats');
    return data;
  }
};

export type AssistantStatsDays = 1 | 7 | 30;

export interface AssistantDailyStats {
  date: string;
  messages: number;
  conversations: number;
  opens: number;
}

export interface AssistantStats {
  opens: number;
  uniqueVisitors: number;
  messages: number;
  conversations: number;
  messagesPerConversation: number | null;
  openToMessageRate: number | null;
  quickReplyClicks: number;
  introTalkClicks: number;
  outcomes: Record<string, number>;
  chatSteps: Record<string, number>;
  fallbackRate: number | null;
  latencyMedianMs: number | null;
  latencyP95Ms: number | null;
  authenticatedShare: number | null;
  daily: AssistantDailyStats[];
}

export type AssistantMessageKind = 'all' | 'chat' | 'debrief';

export interface AssistantMessageSample {
  askedAt: string | null;
  debrief: boolean;
  question: string | null;
  reply: string | null;
}

export const assistantStatsApi = {
  getStats: async (days: AssistantStatsDays): Promise<AssistantStats> => {
    const { data } = await apiClient.get('/admin/assistant/stats', { params: { days } });
    return data;
  },
  getMessages: async (kind: AssistantMessageKind, limit = 50): Promise<AssistantMessageSample[]> => {
    const { data } = await apiClient.get('/admin/assistant/messages', { params: { kind, limit } });
    return data;
  }
};

export interface AdminProfile {
  id: number;
  code: string;
  name: string;
  description?: string;
  active: boolean;
  allowedTypes: string[];
  displayOrder: number;
  announced: boolean;
  generationGuidelines?: string;
}

export interface AdminProfileRequest {
  code: string;
  name: string;
  description?: string;
  active?: boolean;
  allowedTypes: string[];
  displayOrder?: number;
  announced?: boolean;
  generationGuidelines?: string;
}

export interface AdminCategory {
  id: number;
  name: string;
  description?: string;
  profileIds: number[];
  challengeCount: number;
  placementCount: number;
}

export interface AdminCategoryRequest {
  name: string;
  description?: string;
  profileIds?: number[];
}

export const adminCategoryApi = {
  getAll: async (): Promise<AdminCategory[]> => {
    const { data } = await apiClient.get('/admin/categories');
    return data;
  },

  create: async (request: AdminCategoryRequest): Promise<AdminCategory> => {
    const { data } = await apiClient.post('/admin/categories', request);
    return data;
  },

  update: async (id: number, request: AdminCategoryRequest): Promise<AdminCategory> => {
    const { data } = await apiClient.put(`/admin/categories/${id}`, request);
    return data;
  },

  remove: async (id: number): Promise<void> => {
    await apiClient.delete(`/admin/categories/${id}`);
  }
};

export interface AdminPlacementCategoryCount {
  name: string;
  count: number;
  required: number;
  missing: boolean;
}

export interface AdminPlacementPosition {
  displayOrder: number;
  difficulty: string;
  challengeType: string;
  categories: AdminPlacementCategoryCount[];
  showcaseCount: number;
}

export interface AdminPlacementPositions {
  profileId: number;
  available: boolean;
  positionCount: number;
  positions: AdminPlacementPosition[];
  warnings: string[];
}

export interface AdminPlacementPositionRequest {
  difficulty: string;
  challengeType: string;
  categories: string[];
}

export interface AdminPlacementPositionsRequest {
  positions: AdminPlacementPositionRequest[];
}

export const adminProfileApi = {
  getProfiles: async (): Promise<AdminProfile[]> => {
    const { data } = await apiClient.get('/admin/profiles');
    return data;
  },

  getProfileCategories: async (id: number): Promise<Category[]> => {
    const { data } = await apiClient.get(`/admin/profiles/${id}/categories`);
    return data;
  },

  createProfile: async (request: AdminProfileRequest): Promise<AdminProfile> => {
    const { data } = await apiClient.post('/admin/profiles', request);
    return data;
  },

  updateProfile: async (id: number, request: AdminProfileRequest): Promise<AdminProfile> => {
    const { data } = await apiClient.put(`/admin/profiles/${id}`, request);
    return data;
  },

  setActive: async (id: number, active: boolean): Promise<AdminProfile> => {
    const { data } = await apiClient.patch(`/admin/profiles/${id}/active`, null, { params: { active } });
    return data;
  },

  getPlacementPositions: async (id: number): Promise<AdminPlacementPositions> => {
    const { data } = await apiClient.get(`/admin/profiles/${id}/placement-positions`);
    return data;
  },

  replacePlacementPositions: async (
    id: number,
    request: AdminPlacementPositionsRequest
  ): Promise<AdminPlacementPositions> => {
    const { data } = await apiClient.put(`/admin/profiles/${id}/placement-positions`, request);
    return data;
  }
};

export interface AdminScenario {
  id: number;
  title: string;
  description?: string;
  mode: string;
  active: boolean;
  stepCount: number;
}

export interface AdminScenarioStep {
  challengeId: number;
  title: string;
  stepOrder?: number;
}

export const scenarioApi = {
  getScenarios: async (params: { page?: number; size?: number } = {}): Promise<Page<AdminScenario>> => {
    const { data } = await apiClient.get('/admin/scenarios', { params });
    return data;
  },

  getScenarioSteps: async (id: number): Promise<AdminScenarioStep[]> => {
    const { data } = await apiClient.get(`/admin/scenarios/${id}/steps`);
    return data;
  },

  createScenario: async (request: { title: string; description?: string }): Promise<AdminScenario> => {
    const { data } = await apiClient.post('/admin/scenarios', request);
    return data;
  }
};

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
}

export const adminApi = {
  searchChallenges: async (params?: {
    search?: string;
    status?: string;
    type?: string;
    difficulty?: string;
    profileId?: number;
    page?: number;
    size?: number;
  }): Promise<Page<AdminChallengeResponse>> => {
    const { data } = await apiClient.get('/admin/challenges', { params });
    return data;
  },

  getChallenge: async (id: number): Promise<AdminChallengeResponse> => {
    const { data } = await apiClient.get(`/admin/challenges/${id}`);
    return data;
  },

  createChallenge: async (request: AdminChallengeRequest): Promise<AdminChallengeResponse> => {
    const { data } = await apiClient.post('/admin/challenges', request);
    return data;
  },

  updateChallenge: async (id: number, request: AdminChallengeRequest): Promise<AdminChallengeResponse> => {
    const { data } = await apiClient.put(`/admin/challenges/${id}`, request);
    return data;
  },

  changeStatus: async (id: number, status: string): Promise<AdminChallengeResponse> => {
    const { data } = await apiClient.patch(`/admin/challenges/${id}/status`, null, { params: { status } });
    return data;
  }
};

const readableHttpMessage = (status: number, fallback: string): string => {
  return (
    status === 400 ? 'Requête ou sélection invalide.'
      : status === 429 ? 'Quota de génération épuisé : réessayez plus tard.'
      : status === 502 ? 'Fournisseur inaccessible ou réponse invalide.'
      : status === 503 ? 'La génération automatique n’est pas configurée.'
      : status === 504 ? 'Délai d’attente de la génération dépassé.'
      : fallback
  );
};

export const assistApi = {
  prompt: async (request: AssistedPromptRequest): Promise<{ prompt: string }> => {
    const { data } = await apiClient.post('/admin/generation/assist/prompt', request);
    return data;
  },
  analyze: async (json: string, profileIds?: number[]): Promise<AssistedAnalysis> => {
    const { data } = await apiClient.post('/admin/generation/assist/analyze', { json, profileIds });
    return data;
  },
  importJson: async (
    json: string,
    status: 'DRAFT' | 'VALIDATED' = 'DRAFT',
    profileIds?: number[],
  ): Promise<GenerationReport> => {
    const { data } = await apiClient.post('/admin/generation/assist/import', { json, status, profileIds });
    return data;
  },
};

export const generationApi = {
  options: async (): Promise<GenerationOptions> => {
    const { data } = await apiClient.get('/admin/generation/options');
    return data;
  },
  generate: async (request: GenerationRequest): Promise<GenerationReport> => {
    const { data } = await apiClient.post('/admin/challenges/generate', request);
    return data;
  },
  mapError: (err: unknown): { status: number; message: string } => {
    const response = (err as { response?: { status?: number; data?: { message?: string } } }).response;
    if (!response) {
      return { status: 0, message: 'Impossible de contacter le service de génération.' };
    }
    const message = response.data?.message ?? readableHttpMessage(response.status ?? 0, 'Erreur lors de la génération.');
    return { status: response.status ?? 0, message };
  }
};

export type QualityReason =
  | 'LONGEST_RIGHT'
  | 'MUCH_LONGER_RIGHT'
  | 'CARICATURE'
  | 'TOO_EASY_REAL'
  | 'TOO_LONG'
  | 'SUSPICIOUS_HARD';

export interface QualityProfile {
  code: string;
  name: string;
  scanned: number;
  easy: number;
  averageScore: number;
}

export interface QualitySummary {
  scanned: number;
  easy: number;
  medium: number;
  fine: number;
  suspicious: number;
  averageScore: number;
  reasons: Record<QualityReason, number>;
  profiles: QualityProfile[];
  scannedAt: string | null;
}

export interface QualityQuestion {
  id: number;
  title: string;
  type: string;
  difficulty: string;
  profiles: string[];
  score: number;
  reasons: QualityReason[];
  answers: number;
  successRate: number | null;
}

export interface QualityScanResult {
  scanned: number;
  easy: number;
  suspicious: number;
  durationMs: number;
}

export interface QualityQuestionFilters {
  profile?: string;
  reason?: QualityReason;
  limit?: number;
}

export const qualityApi = {
  scan: async (): Promise<QualityScanResult> => {
    const { data } = await apiClient.post('/admin/quality/scan');
    return data;
  },
  getSummary: async (): Promise<QualitySummary> => {
    const { data } = await apiClient.get('/admin/quality/summary');
    return data;
  },
  getQuestions: async (filters: QualityQuestionFilters): Promise<QualityQuestion[]> => {
    const { data } = await apiClient.get('/admin/quality/questions', { params: filters });
    return data;
  },
};
