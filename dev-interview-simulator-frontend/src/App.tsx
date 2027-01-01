import { useState, useRef, useCallback } from 'react';
import type {
  StartSimulationRequest,
  SimulationResponse,
  SimulationResultDTO,
  ChallengeType,
  DifficultyLevel,
} from './types';
import { simulationApi } from './api/simulationApi';
import { profileApi } from './api/profileApi';
import {
  DEFAULT_PROFILE_CODE,
  findProfileByCode,
  readStoredProfileCode,
  writeStoredProfileCode,
  type ActiveProfile,
} from './api/activeProfile';
import type { Profile } from './api/profileApi';
import { userStatsApi } from './api/userStatsApi';
import {
  markGuestTestCompleted,
  pruneGuestSimulations,
  saveGuestSimulation,
} from './api/guestSimulations';
import { SetupScreen } from './components/SetupScreen';
import { QuizScreen } from './components/QuizScreen';
import { useEffect } from 'react';
import { authApi } from './api/authApi';
import { ResultScreen } from './components/ResultScreen';
import { Navbar } from './components/common/Navbar';
import { TechRibbon } from './components/TechRibbon';
import { PlacementProfilesPage } from './components/PlacementProfilesPage';
import { Footer } from './components/common/Footer';
import { AssistantWidget } from './components/AssistantWidget';
import { AlertCircle, X } from 'lucide-react';
import { UserDashboard } from './components/UserDashboard';
import { ProfileIntroModal } from './components/ProfileIntroModal';
import { LaboboIntroModal } from './components/LaboboIntroModal';
import {
  LABOBO_CONTINUE_PLACEMENT_EVENT,
  LABOBO_OPEN_EVENT,
  LABOBO_SIGNUP_EVENT,
  LABOBO_START_PLACEMENT_EVENT,
  type LaboboStartPlacementDetail,
  LABOBO_START_SIMULATION_EVENT,
  hasSeenLaboboIntro,
  markLaboboIntroSeen,
  type LaboboContinuePlacementDetail,
  type LaboboStartSimulationDetail,
} from './utils/laboboIntro';
import { UserAccessModal, type AuthUser } from './components/UserAccessModal';
import { PopupPresence } from './components/common/PopupPresence';
import { AdminDashboard } from './components/AdminDashboard';
import { SettingsScreen } from './components/SettingsScreen';
import { PrivacyPolicy } from './components/PrivacyPolicy';
import { LoadingNotice } from './components/common/LoadingNotice';
import { estimatePlacementLevel, placementNextDifficulty } from './utils/placementLevel';
import {
  readPlacementSeenChallengeIds,
  savePlacementSeenChallengeIds,
} from './api/placementSeen';
import { trackEvent } from './api/events';
import { AppSplash } from './components/AppSplash';
import { StackChoiceProvider } from './components/StackPicker';

type ScreenState =
  | 'SETUP'
  | 'QUIZ'
  | 'RESULT'
  | 'DASHBOARD'
  | 'ADMIN'
  | 'SETTINGS'
  | 'PRIVACY'
  | 'PLACEMENT_PROFILES';

type LoadingAction = { message: string; detail: string };

const LOADING_REVISE: LoadingAction = {
  message: 'Labobo prépare ta révision…',
  detail: 'Il cible les questions sur ton point faible, un instant.',
};

const LOADING_SIMULATION: LoadingAction = {
  message: 'Labobo prépare ton test…',
  detail: 'Il choisit des questions à ta mesure, un instant.',
};

const DIFFICULTY_ORDER: DifficultyLevel[] = ['JUNIOR', 'INTERMEDIATE', 'ADVANCED'];

// La plus élevée des deux difficultés (ignore les valeurs absentes).
const highestDifficulty = (
  first?: DifficultyLevel | null,
  second?: DifficultyLevel | null
): DifficultyLevel | undefined => {
  if (!first) return second ?? undefined;
  if (!second) return first;
  return DIFFICULTY_ORDER.indexOf(first) >= DIFFICULTY_ORDER.indexOf(second) ? first : second;
};

const LOADING_RESULT: LoadingAction = {
  message: 'Labobo récupère ton bilan…',
  detail: 'Ton compte rendu arrive dans un instant.',
};

const SITE_TITLE = "InterviewLab · Simulateur d'entretien technique gratuit";

const SCREEN_TITLES: Record<ScreenState, string> = {
  SETUP: SITE_TITLE,
  QUIZ: 'Simulation en cours · InterviewLab',
  RESULT: 'Ton bilan · InterviewLab',
  DASHBOARD: 'Mon tableau de bord · InterviewLab',
  ADMIN: 'Administration · InterviewLab',
  SETTINGS: 'Paramètres · InterviewLab',
  PRIVACY: 'Politique de confidentialité · InterviewLab',
  PLACEMENT_PROFILES: 'Test de niveau · InterviewLab',
};

export default function App() {
  const [screen, setScreen] = useState<ScreenState>('SETUP');
  const [selectedDashboardMode, setSelectedDashboardMode] = useState<ChallengeType>('SITUATIONAL_QCM');
  const [simulation, setSimulation] = useState<SimulationResponse | null>(null);
  const [summary, setSummary] = useState<SimulationResultDTO | null>(null);
  const [justCompletedResult, setJustCompletedResult] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [loadingAction, setLoadingAction] = useState<LoadingAction | null>(null);
  const [user, setUser] = useState<AuthUser | null>(null);
  const [authReady, setAuthReady] = useState(false);
  // Après un bilan, « Lancer une nouvelle session » doit retomber sur le choix
  // du type de challenge : le profil ne doit plus être demandé.
  const [skipProfileStepOnSetup, setSkipProfileStepOnSetup] = useState(false);
  const [reviseCategoryIds, setReviseCategoryIds] = useState<number[] | null>(null);
  const [reviseSkillIds, setReviseSkillIds] = useState<number[] | null>(null);
  const [showAccessModal, setShowAccessModal] = useState(false);
  const [accessModalInitialMode, setAccessModalInitialMode] = useState<'login' | 'register'>('login');
  const [accessModalGoogleFirst, setAccessModalGoogleFirst] = useState(false);
  const [isPlacementSimulation, setIsPlacementSimulation] = useState(false);
  const [setupInitialDifficulty, setSetupInitialDifficulty] = useState<DifficultyLevel | undefined>();
  // Niveau stocké du compte : sert à présélectionner la difficulté et à cibler
  // la révision. Reste nul pour un invité ou si l'appel échoue.
  const [accountLevel, setAccountLevel] = useState<DifficultyLevel | null>(null);
  const [profiles, setProfiles] = useState<Profile[]>([]);
  const [activeProfile, setActiveProfile] = useState<ActiveProfile | null>(null);
  const [simulationProfileCode, setSimulationProfileCode] = useState(DEFAULT_PROFILE_CODE);
  const [profilesReady, setProfilesReady] = useState(false);
  const [profileSelectionMode, setProfileSelectionMode] = useState(false);
  // Profil choisi via « Ajouter un profil » : il n'est activé qu'au lancement
  // d'une simulation, pour ne pas créer un profil vide dans le dashboard.
  const [pendingProfile, setPendingProfile] = useState<Profile | null>(null);
  // Vrai dès que l'écran SETUP affiche la configuration (et non le choix du profil).
  const [setupOnConfiguration, setSetupOnConfiguration] = useState(false);
  const [dashboardRefreshKey, setDashboardRefreshKey] = useState(0);
  const [showProfileIntro, setShowProfileIntro] = useState(false);
  const [showLaboboIntro, setShowLaboboIntro] = useState(false);
  const introFetchedFor = useRef<number | null>(null);
  const profileEntryHandled = useRef(false);
  // Garde anti double-clic sur « Réviser » : évite deux démarrages simultanés.
  const reviseInFlight = useRef(false);
  const resultInFlight = useRef(false);
  const landingTracked = useRef(false);
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    document.title = SCREEN_TITLES[screen];
  }, [screen]);

  // Une erreur de lancement s'affiche dans un bandeau en haut de la page ;
  // on y amène l'utilisateur pour qu'il ne reste pas devant l'écran de config.
  useEffect(() => {
    if (!error) return;
    window.requestAnimationFrame(() => {
      errorRef.current?.scrollIntoView({
        behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches
          ? 'auto'
          : 'smooth',
        block: 'center',
      });
    });
  }, [error]);
  const questionIndexRef = useRef<number | null>(null);
  const handleQuestionIndexChange = useCallback((index: number) => {
    questionIndexRef.current = index;
  }, []);
  // Nombre de simulations terminées par l'invité dans SA session (sessionStorage).
  // Côté backend, tous les invités partagent default_user : un compteur serveur
  // serait faussé — donc zéro architecture ajoutée, compteur local uniquement.
  const [guestSimulationCount, setGuestSimulationCount] = useState(() => {
    try {
      return Number(sessionStorage.getItem('guest_simulation_count')) || 0;
    } catch {
      return 0;
    }
  });

  const openProfileSelection = useCallback(() => {
    setSimulation(null);
    setSummary(null);
    setError(null);
    setPendingProfile(null);
    setSetupInitialDifficulty(undefined);
    setSkipProfileStepOnSetup(false);
    setProfileSelectionMode(true);
    // « Ajouter un profil » ouvre la page de choix des profils (même écran que
    // le test de niveau, en variante « nouveau profil »).
    setScreen('PLACEMENT_PROFILES');
    window.requestAnimationFrame(() => {
      window.scrollTo({ top: 0, behavior: 'auto' });
    });
  }, []);

  useEffect(() => {
    if (!landingTracked.current) {
      landingTracked.current = true;
      trackEvent('landing_viewed');
    }
    pruneGuestSimulations(readStoredProfileCode() ?? DEFAULT_PROFILE_CODE);
    const storedUser = localStorage.getItem('user');
    const token = localStorage.getItem('jwt_token');
    if (storedUser && token) {
      try {
        const parsed = JSON.parse(storedUser);
        setUser(parsed);
        setScreen('DASHBOARD');
      } catch (e) {
        localStorage.removeItem('user');
        localStorage.removeItem('jwt_token');
      }
    }
    setAuthReady(true);

    const handlePageUnload = () => {
      if (screen === 'QUIZ' && simulation?.status === 'IN_PROGRESS') {
        simulationApi.abandonSimulationOnUnload(simulation.id, simulation.guestAccessToken);
        trackEvent('simulation_abandoned', {
          simulationId: simulation.id,
          mode: simulation.mode,
          difficulty: simulation.difficulty,
          questionIndex: questionIndexRef.current,
        });
      }
    };
    const handleVisibilityChange = () => {
      if (screen === 'QUIZ' && simulation?.status === 'IN_PROGRESS' && document.visibilityState === 'hidden') {
        simulationApi.abandonSimulationOnUnload(simulation.id, simulation.guestAccessToken);
        trackEvent('simulation_abandoned', {
          simulationId: simulation.id,
          mode: simulation.mode,
          difficulty: simulation.difficulty,
          questionIndex: questionIndexRef.current,
        });
      }
    };
    window.addEventListener('pagehide', handlePageUnload);
    window.addEventListener('visibilitychange', handleVisibilityChange);
    const handleAuthLogout = () => {
      setUser(null); setSimulation(null); setSummary(null); setError(null); setPendingProfile(null); setSetupInitialDifficulty(undefined); setSetupOnConfiguration(false); setProfileSelectionMode(false); setSkipProfileStepOnSetup(false); setReviseCategoryIds(null); setReviseSkillIds(null);
      setScreen('SETUP'); window.requestAnimationFrame(() => window.scrollTo({ top: 0, behavior: 'auto' }));
    };

    window.addEventListener('auth:logout', handleAuthLogout);
    return () => {
      window.removeEventListener('pagehide', handlePageUnload);
      window.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, []);

  useEffect(() => {
    const onLaboboSignup = () => {
      setAccessModalInitialMode('register');
      setAccessModalGoogleFirst(false);
      setShowAccessModal(true);
    };
    window.addEventListener(LABOBO_SIGNUP_EVENT, onLaboboSignup);
    return () => window.removeEventListener(LABOBO_SIGNUP_EVENT, onLaboboSignup);
  }, []);

  useEffect(() => {
    if (!authReady) return;
    let isMounted = true;
    const loadProfiles = async () => {
      let list: Profile[] = [];
      try {
        list = await profileApi.getProfiles();
      } catch {
        list = [];
      }
      if (!isMounted) return;
      setProfiles(list);
      if (user && !profileEntryHandled.current) {
        profileEntryHandled.current = true;
        if (window.location.hash === '#profils'
          && list.filter((profile) => profile.available).length >= 2) {
          window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}`);
          openProfileSelection();
        }
      }
      if (user) {
        const serverProfile = await profileApi.getActiveProfile().catch(() => null);
        if (!isMounted) return;
        setActiveProfile(serverProfile ?? findProfileByCode(list, readStoredProfileCode()));
      } else {
        const resolved = findProfileByCode(list, readStoredProfileCode());
        if (!isMounted) return;
        setActiveProfile(resolved);
        if (resolved && readStoredProfileCode() !== resolved.code) {
          writeStoredProfileCode(resolved.code);
        }
      }
      if (isMounted) setProfilesReady(true);
    };
    loadProfiles();
    return () => {
      isMounted = false;
    };
  }, [authReady, user, openProfileSelection]);

  useEffect(() => {
    if (!user || screen !== 'DASHBOARD' || user.id === undefined) return;
    if (!hasSeenLaboboIntro(user.id)) setShowLaboboIntro(true);
  }, [user, screen]);

  useEffect(() => {
    if (!user || screen !== 'DASHBOARD' || user.id === undefined) return;
    if (profiles.filter((profile) => profile.available).length < 2) return;
    if (introFetchedFor.current === user.id) return;
    introFetchedFor.current = user.id;
    profileApi.getProfileIntro()
      .then((intro) => {
        if (!intro.seen) setShowProfileIntro(true);
      })
      .catch(() => {});
  }, [user, screen, profiles]);

  useEffect(() => {
    if (!user) {
      setAccountLevel(null);
      return;
    }
    let isMounted = true;
    userStatsApi.getLevel()
      .then((level) => {
        if (isMounted) setAccountLevel(level.currentLevel);
      })
      .catch(() => {
        if (isMounted) setAccountLevel(null);
      });
    return () => {
      isMounted = false;
    };
  }, [user]);

  // Lancement unique de session (Setup, « Nouvelle simulation », Réviser).
  // Retourne true si le quiz a démarré : permet aux appelsants de basculer
  // vers l'écran de configuration en cas d'échec (repli).
  const handleStartSimulation = async (
    request: StartSimulationRequest,
    failureMessage =
      'Impossible de lancer la session. Veuillez vérifier que le serveur backend Spring Boot est actif sur le port 8080.',
    pendingAction: LoadingAction = LOADING_SIMULATION
  ): Promise<boolean> => {
    setLoadingAction(pendingAction);
    setLoading(true);
    setError(null);
    try {
      // Un profil choisi mais pas encore activé (parcours « Ajouter un profil »)
      // n'est initialisé qu'ici, au moment où une simulation démarre dessus.
      let profileId = request.profileId ?? activeProfile?.id;
      if (pendingProfile && user) {
        const activated = await activateProfile(pendingProfile.id);
        if (!activated) {
          setError("Impossible d'activer ce profil. Veuillez réessayer.");
          return false;
        }
        profileId = activated.id;
        setPendingProfile(null);
      }
      const profileCode = profiles.find((profile) => profile.id === profileId)?.code
        ?? activeProfile?.code
        ?? readStoredProfileCode()
        ?? DEFAULT_PROFILE_CODE;
      const profileRequest = profileId !== undefined
        ? { ...request, profileId }
        : request;
      const placementRequest = profileRequest.placement
        ? {
            ...profileRequest,
            excludeChallengeIds: readPlacementSeenChallengeIds(profileCode),
          }
        : profileRequest;
      const data = await simulationApi.startSimulation(placementRequest);

      if (!Array.isArray(data.challenges) || data.challenges.length === 0) {
        throw new Error('La session reçue ne contient aucune question.');
      }

      saveGuestSimulation(data, profileCode);
      setSimulationProfileCode(profileCode);
      if (placementRequest.placement) {
        savePlacementSeenChallengeIds(
          data.challenges.map((challenge) => challenge.challengeId),
          profileCode
        );
      }
      trackEvent('simulation_started', {
        simulationId: data.id,
        mode: data.mode,
        difficulty: data.difficulty,
        metadata: request.placement ? { placement: true } : null,
      });
      setSimulation(data);
      setIsPlacementSimulation(Boolean(request.placement));
      setScreen('QUIZ');
      // Même mécanisme que goToSetup : sur mobile, un défilement lancé avant
      // le remplacement de l'écran est parfois abandonné — on le rejoue après
      // le rendu, en défilement instantané.
      if (window.matchMedia('(max-width: 639px)').matches) {
        window.requestAnimationFrame(() => {
          window.scrollTo({ top: 0, behavior: 'auto' });
        });
      } else {
        window.scrollTo({ top: 0, behavior: 'smooth' });
      }
      return true;
    } catch (err) {
      console.error(err);
      // Message serveur réel si disponible (le backend renvoie désormais de
      // vrais codes HTTP, donc Axios rejette) — plus fiable que le générique.
      const serverMessage = (err as { response?: { data?: { message?: string } } })
        ?.response?.data?.message;
      setError(serverMessage || failureMessage);
      return false;
    } finally {
      setLoadingAction(null);
      setLoading(false);
    }
  };

  const handleFinishQuiz = async () => {
    if (!simulation) return;
    setLoading(true);
    setError(null);
    try {
      // Clore la session côté serveur (statut COMPLETED) AVANT le bilan :
      // sans cet appel la simulation resterait IN_PROGRESS en base et les
      // compteurs du dashboard afficheraient « 0 terminée ». Best-effort :
      // si la clôture échoue, le bilan reste affichable (/result ne dépend
      // pas du statut).
      // Clôture côté serveur : best-effort, l'événement est émis quand même
      // car le bilan peut s'afficher même si le statut serveur n'a pas changé.
      let completed = false;
      try {
        await simulationApi.completeSimulation(simulation.id, simulation.guestAccessToken ?? undefined);
        completed = true;
      } catch (completeErr) {
        console.error('Clôture de la simulation impossible', completeErr);
      }
      trackEvent('simulation_completed', {
        simulationId: simulation.id,
        mode: simulation.mode,
        difficulty: simulation.difficulty,
      });
      const data = await simulationApi.getSimulationResult(simulation.id, simulation.guestAccessToken ?? undefined);
      trackEvent('result_viewed', {
        simulationId: simulation.id,
        mode: simulation.mode,
        difficulty: simulation.difficulty,
      });
      setSummary(data);
      setJustCompletedResult(completed);
      if (!user) markGuestTestCompleted(simulationProfileCode);
      setScreen('RESULT');
      if (!user) {
        setGuestSimulationCount((current) => {
          const next = current + 1;
          try {
            sessionStorage.setItem('guest_simulation_count', String(next));
          } catch {
            /* stockage indisponible : le compteur reste valable pour la session */
          }
          return next;
        });
      }
      window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (err) {
      console.error(err);
      setError('Impossible de récupérer le compte-rendu de la simulation.');
    } finally {
      setLoading(false);
    }
  };

  // Quitter en cours de quiz : marque la session ABANDONNÉE (best-effort)
  // pour que les compteurs du dashboard reflètent la réalité. Seules les
  // sessions encore IN_PROGRESS basculent (jamais un bilan déjà consulté).
  const handleQuit = () => {
    if (screen === 'SETUP' && profileSelectionMode) {
      setProfileSelectionMode(false);
      setSimulation(null);
      setSummary(null);
      setError(null);
      setScreen('DASHBOARD');
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }

    if (screen === 'QUIZ' && simulation?.status === 'IN_PROGRESS') {
      simulationApi.abandonSimulation(simulation.id, simulation.guestAccessToken).catch((err) => {
        console.error('Abandon de la simulation impossible', err);
      });
      trackEvent('simulation_abandoned', {
        simulationId: simulation.id,
        mode: simulation.mode,
        difficulty: simulation.difficulty,
        questionIndex: questionIndexRef.current,
      });
    }

    if (screen === 'QUIZ' && user) {
      setSimulation(null);
      setSummary(null);
      setError(null);
      setScreen('DASHBOARD');
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }

    handleRestart();
  };

  // Sur mobile, un défilement lancé avant le remplacement de l'écran (page
  // longue → page courte) est parfois abandonné par le navigateur : on le
  // rejoue juste après le rendu, en défilement instantané.
  const scrollToTopAfterRender = () => {
    window.requestAnimationFrame(() => {
      window.scrollTo({ top: 0, behavior: 'auto' });
    });
  };

  const goToSetup = ({ skipProfile = false }: { skipProfile?: boolean } = {}) => {
    setSimulation(null);
    setSummary(null);
    setError(null);
    setProfileSelectionMode(false);
    setSkipProfileStepOnSetup(skipProfile);
    setScreen('SETUP');
    scrollToTopAfterRender();
  };

  // Depuis le bilan ou un abandon : toujours le choix du challenge.
  const handleRestart = () => goToSetup({ skipProfile: true });

  const handleHome = () => {
    setProfileSelectionMode(false);
    setPendingProfile(null);
    if (user) {
      setSimulation(null);
      setSummary(null);
      setError(null);
      setScreen('DASHBOARD');
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    goToSetup();
  };

  const handleAuthenticated = (authenticatedUser: AuthUser) => {
    setUser(authenticatedUser);
    if (screen === 'RESULT' && simulation) {
      simulationApi.getSimulationResult(simulation.id)
        .then((data) => {
          setSummary(data);
          setScreen('RESULT');
          window.scrollTo({ top: 0, behavior: 'smooth' });
        })
        .catch((err) => {
          console.error('Rafraîchissement du bilan après authentification impossible', err);
          setScreen('RESULT');
        });
      return;
    }
    setSimulation(null);
    setSummary(null);
    setError(null);
    setScreen('DASHBOARD');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const handleOpenSetup = () => {
    setSetupInitialDifficulty(undefined);
    goToSetup();
  };

  const handleStartAtLevel = (difficulty: DifficultyLevel) => {
    setSetupInitialDifficulty(difficulty);
    goToSetup({ skipProfile: true });
  };

  const handleContinuePlacement = () => {
    if (!summary) return;
    setSetupInitialDifficulty(placementNextDifficulty(estimatePlacementLevel(summary.questions)));
    goToSetup({ skipProfile: true });
  };

  useEffect(() => {
    const onLaboboContinuePlacement = (event: Event) => {
      const detail = (event as CustomEvent<LaboboContinuePlacementDetail>).detail;
      if (!detail || screen !== 'RESULT' || summary?.simulationId !== detail.simulationId) return;
      handleContinuePlacement();
    };
    const onLaboboStartSimulation = (event: Event) => {
      const detail = (event as CustomEvent<LaboboStartSimulationDetail>).detail;
      if (!detail?.simulation) return;
      void handleStartSimulation(detail.simulation);
    };
    window.addEventListener(LABOBO_CONTINUE_PLACEMENT_EVENT, onLaboboContinuePlacement);
    window.addEventListener(LABOBO_START_SIMULATION_EVENT, onLaboboStartSimulation);
    return () => {
      window.removeEventListener(LABOBO_CONTINUE_PLACEMENT_EVENT, onLaboboContinuePlacement);
      window.removeEventListener(LABOBO_START_SIMULATION_EVENT, onLaboboStartSimulation);
    };
  });

  // Page Paramètres (profil + apparence) — accessible depuis le menu utilisateur.
  const handleOpenPrivacy = () => {
    setScreen('PRIVACY');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const handleOpenSettings = () => {
    setScreen('SETTINGS');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Page dédiée au choix du profil pour le test de niveau : remplace la
  // modale de la landing, illisible sur mobile.
  const handleOpenPlacementProfiles = () => {
    setError(null);
    setScreen('PLACEMENT_PROFILES');
    scrollToTopAfterRender();
  };


  const handleStartPlacementFromProfiles = async (profile: Profile) => {
    const selected = await handleSelectProfile(profile);
    if (!selected) return;
    await handleStartSimulation({
      mode: 'SITUATIONAL_QCM',
      placement: true,
      profileId: profile.id,
    });
  };


  // Depuis « Ajouter un profil » : on mémorise le profil choisi et on ouvre
  // directement la configuration du challenge (pas le test de niveau).
  // L'activation n'a lieu qu'au lancement de la simulation.
  const handleStartConfigurationFromProfiles = (profile: Profile) => {
    setPendingProfile(profile);
    goToSetup({ skipProfile: true });
  };

  // Réviser depuis le dashboard : lance directement une simulation CIBLÉE sur
  // la compétence — même moteur de création que l'écran Setup (mode QCM par
  // défaut, toutes difficultés pour maximiser le pool). Repli : écran de
  // configuration pré-pré-sélectionné si aucune question n'est disponible.
  const handleRevise = async (
    filters: { categoryIds?: number[]; skillIds?: number[]; difficulty?: DifficultyLevel }
  ) => {
    if (reviseInFlight.current) return;
    reviseInFlight.current = true;
    // Difficulté la plus élevée entre le niveau du compte et celle de la
    // simulation d'où vient le point faible (si elle est connue).
    const difficulty = highestDifficulty(accountLevel, filters.difficulty);
    try {
      const started = await handleStartSimulation(
        { mode: 'SITUATIONAL_QCM', ...filters, difficulty },
        'Aucune question ciblée disponible pour cette compétence pour le moment. Vous pouvez préparer votre session manuellement.',
        LOADING_REVISE
      );
      if (started) {
        setReviseCategoryIds(null);
        setReviseSkillIds(null);
      } else {
        setReviseCategoryIds(filters.categoryIds ?? null);
        setReviseSkillIds(filters.skillIds ?? null);
        goToSetup();
      }
    } finally {
      reviseInFlight.current = false;
    }
  };

  const activateProfile = async (profileId: number): Promise<Profile | null> => {
    const updated = await profileApi.updateActiveProfile(profileId).catch(() => null);
    if (!updated) return null;
    setActiveProfile(updated);
    setProfiles((current) => current.map((item) => (
      item.id === updated.id ? updated : item
    )));
    setDashboardRefreshKey((current) => current + 1);
    return updated;
  };

  const handleSelectProfile = async (profile: ActiveProfile): Promise<boolean> => {
    if (user) {
      if (profile.id === undefined) return false;
      const updated = await activateProfile(profile.id);
      if (!updated) {
        setError('Impossible d\'activer ce profil. Veuillez réessayer.');
        return false;
      }
      trackEvent('profile_selected', {
        metadata: { profileId: profile.id, profileCode: profile.code, source: 'carousel' },
      });
      return true;
    }
    writeStoredProfileCode(profile.code);
    setActiveProfile(profile);
    trackEvent('profile_selected', {
      metadata: { profileId: profile.id ?? null, profileCode: profile.code, source: 'carousel' },
    });
    return true;
  };

  useEffect(() => {
    const onLaboboStartPlacement = (event: Event) => {
      const profileId = (event as CustomEvent<LaboboStartPlacementDetail | undefined>).detail?.profileId;
      const profile = profiles.find((item) => item.id === profileId && item.available);
      if (profile) {
        void handleStartPlacementFromProfiles(profile);
      } else {
        handleOpenPlacementProfiles();
      }
    };
    window.addEventListener(LABOBO_START_PLACEMENT_EVENT, onLaboboStartPlacement);
    return () => window.removeEventListener(LABOBO_START_PLACEMENT_EVENT, onLaboboStartPlacement);
  });

  const handleSwitchProfile = async (profileId: number): Promise<boolean> => {
    const updated = await activateProfile(profileId);
    if (!updated) return false;
    trackEvent('profile_selected', {
      metadata: {
        profileId,
        profileCode: profiles.find((profile) => profile.id === profileId)?.code ?? null,
        source: 'switcher',
      },
    });
    return true;
  };

  const closeProfileIntro = () => {
    setShowProfileIntro(false);
    if (user?.id === undefined) return;
    profileApi.markProfileIntroSeen().catch(() => {});
  };

  const closeLaboboIntro = () => {
    setShowLaboboIntro(false);
    if (user?.id !== undefined) markLaboboIntroSeen(user.id);
  };

  const talkToLabobo = () => {
    trackEvent('assistant_intro_talk_clicked');
    closeLaboboIntro();
    window.dispatchEvent(new Event(LABOBO_OPEN_EVENT));
  };

  const handleOpenResult = async (simulationId: number) => {
    if (resultInFlight.current) return;
    resultInFlight.current = true;
    setLoadingAction(LOADING_RESULT);
    setError(null);
    try {
      const data = await simulationApi.getSimulationResult(simulationId);
      trackEvent('result_viewed', {
        simulationId: data.simulationId,
        mode: data.mode,
        difficulty: data.difficulty,
      });
      setSummary(data);
      setJustCompletedResult(false);
      setScreen('RESULT');
      window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (err) {
      setError('Impossible de récupérer le détail de cette simulation.');
    } finally {
      resultInFlight.current = false;
      setLoadingAction(null);
    }
  };

  const handleLogout = () => {
    authApi.logout();
    setUser(null); setPendingProfile(null); setSetupInitialDifficulty(undefined); setSetupOnConfiguration(false); setReviseCategoryIds(null); setReviseSkillIds(null);
    goToSetup();
  };

  const handleSelectNavbarMode = (mode: ChallengeType) => {
    setSelectedDashboardMode(mode);
    if (screen !== 'SETUP') {
      setSimulation(null);
      setSummary(null);
      setScreen('SETUP');
    }
  };

  if (!authReady) {
    return (
      <>
        <AppSplash visible />
      </>
    );
  }

  return (
    <StackChoiceProvider profiles={profiles}>
    <AppSplash visible={!profilesReady} />
    <div className="relative min-h-screen flex flex-col overflow-x-clip bg-canvas watermark-pattern text-ink selection:bg-peach-500 selection:text-navy-900">
      {screen === 'SETUP' && (
        <div
          className="pointer-events-none absolute inset-0 z-0 hidden overflow-hidden lg:block"
          aria-hidden="true"
        >
        </div>
      )}

      {/* Editorial Sticky Navbar */}
      <Navbar
        currentScreen={screen}
        mode={simulation?.mode}
        difficulty={simulation?.difficulty}
        onQuit={handleQuit}
        onSelectMode={handleSelectNavbarMode}
        user={user}
        onAuthenticated={handleAuthenticated}
        onLogout={handleLogout}
        onOpenDashboard={() => setScreen('DASHBOARD')}
        onOpenSettings={handleOpenSettings}
        onOpenAdmin={() => setScreen('ADMIN')}
      />

      {screen === 'SETUP' && !setupOnConfiguration && <TechRibbon profiles={profiles} loading={!profilesReady} onSelectProfile={handleSelectProfile} />}

      {/* Main Content Area */}
      <main className={`relative z-10 flex-1 w-full max-w-5xl mx-auto px-4 sm:px-6 py-3 sm:py-4 flex flex-col ${screen === 'QUIZ' ? 'lg:max-w-6xl' : ''}`}>
        {/* Soft Error Banner */}
        {error && (
          <div
            ref={errorRef}
            className="mb-6 p-4 rounded-2xl bg-danger-soft border border-danger-border text-danger text-sm flex items-start justify-between gap-3 shadow-[0_2px_10px_rgba(172,59,97,0.08)] animate-in fade-in duration-200"
          >
            <div className="flex items-start gap-3">
              <AlertCircle className="w-5 h-5 text-crimson-700 flex-shrink-0 mt-0.5" />
              <div>
                <p className="font-semibold text-crimson-800">Erreur de communication</p>
                <p className="text-xs text-crimson-700 mt-0.5">{error}</p>
              </div>
            </div>
            <button
              onClick={() => setError(null)}
              className="text-crimson-700 hover:text-crimson-900 dark:hover:text-white p-1 rounded-md transition cursor-pointer focus-visible:ring-2 focus-visible:ring-navy-900 focus-visible:ring-offset-2 focus-visible:ring-offset-white dark:focus-visible:ring-offset-canvas"
              title="Fermer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        )}

        {/* Dynamic Screen Transitions — key={screen} remounts this container on
            every navigation so .screen-transition (index.css) replays: short
            fade + subtle horizontal slide.
            min-w-0 lets the column shrink to the viewport so only inner scroll
            zones (e.g. the code block) scroll, instead of the whole screen
            stretching horizontally. */}
        <div key={screen} className="screen-transition flex-1 flex flex-col min-w-0">
          {screen === 'SETUP' && (
            <SetupScreen
              key={`${profileSelectionMode ? 'setup-profile-selection' : 'setup'}-${user ? user.id : 'guest'}`}
              onStart={handleStartSimulation}
              onLogin={() => {
                setAccessModalInitialMode('login');
                setAccessModalGoogleFirst(false);
                setShowAccessModal(true);
              }}
              loading={loading}
              activeMode={selectedDashboardMode}
              initialCategoryIds={reviseCategoryIds ?? undefined}
              initialSkillIds={reviseSkillIds ?? undefined}
              skipProfileSelection={user !== null || skipProfileStepOnSetup}
              showProfileSelection={profileSelectionMode}
              initialDifficulty={setupInitialDifficulty}
              accountDifficulty={accountLevel ?? undefined}
              onBack={handleHome}
              isGuest={user === null}
              activeProfileId={pendingProfile?.id ?? activeProfile?.id}
              activeProfileCode={pendingProfile?.code ?? activeProfile?.code}
              allowedTypes={
                profiles.find(
                  (profile) => profile.id === (pendingProfile?.id ?? activeProfile?.id)
                )?.allowedTypes
              }
              profiles={profiles}
              onSelectProfile={handleSelectProfile}
              onOpenProfilePicker={handleOpenPlacementProfiles}
              profilesReady={profilesReady}
              onConfigurationChange={setSetupOnConfiguration}
            />
          )}

          {screen === 'DASHBOARD' && user && (
            <UserDashboard
              key={dashboardRefreshKey}
              user={user}
              activeProfileName={activeProfile?.name}
              activeProfileId={activeProfile?.id}
              availableProfileCount={profiles.filter((profile) => profile.available).length}
              onSwitchProfile={handleSwitchProfile}
              onAddProfile={openProfileSelection}
              onStartSimulation={handleOpenSetup}
              onStartAtLevel={handleStartAtLevel}
              onRevise={handleRevise}
              onOpenResult={handleOpenResult}
            />
          )}

          {screen === 'ADMIN' && user?.role === 'ADMIN' && (
            <AdminDashboard />
          )}

          {screen === 'SETTINGS' && user && (
            <SettingsScreen user={user} onAccountDeleted={handleLogout} />
          )}

          {screen === 'PRIVACY' && <PrivacyPolicy onBack={handleHome} />}

          {screen === 'PLACEMENT_PROFILES' && (
            <PlacementProfilesPage
              profiles={profiles}
              mode={profileSelectionMode ? 'add-profile' : 'placement'}
              loading={loading}
              onStart={
                profileSelectionMode
                  ? handleStartConfigurationFromProfiles
                  : handleStartPlacementFromProfiles
              }
              onBack={() => {
                setError(null);
                if (profileSelectionMode) {
                  // On revient d'où l'on vient : le tableau de bord.
                  setProfileSelectionMode(false);
                  setScreen(user ? 'DASHBOARD' : 'SETUP');
                } else {
                  // Retour à la landing telle qu'on l'a quittée (on ne
                  // réinitialise pas le mode « choix du profil »).
                  setScreen('SETUP');
                }
                scrollToTopAfterRender();
              }}
            />
          )}

          {screen === 'QUIZ' && simulation && (
            <QuizScreen
              simulation={simulation}
              profileName={
                profiles.find((profile) => profile.id === simulation.profileId)?.name
                ?? profiles.find((profile) => profile.code === simulationProfileCode)?.name
              }
              onFinish={handleFinishQuiz}
              onError={setError}
              finishing={loading}
              onQuestionIndexChange={handleQuestionIndexChange}
            />
          )}

          {screen === 'RESULT' && summary && (
            <ResultScreen
              summary={summary}
              onRestart={handleRestart}
              onStart={handleStartSimulation}
              loading={loading}
              isGuest={user === null}
              guestSimulationCount={guestSimulationCount}
              onCreateAccount={() => {
                setAccessModalInitialMode('register');
                setAccessModalGoogleFirst(false);
                setShowAccessModal(true);
              }}
              isPlacement={isPlacementSimulation}
              onContinuePlacement={handleContinuePlacement}
              onBack={handleHome}
              guestAccessToken={simulation?.guestAccessToken ?? undefined}
              justCompleted={justCompletedResult}
            />
          )}
        </div>
      </main>

      {loadingAction && (
        <LoadingNotice overlay message={loadingAction.message} detail={loadingAction.detail} />
      )}

      {/* Modal de création de compte — ouverte depuis le CTA invité du bilan.
          Navbar possède sa propre instance : l'overlay empêche les clics tant
          qu'une modale est ouverte, les deux ne peuvent donc pas se chevaucher. */}
      <PopupPresence open={showAccessModal}>
        {(leaving) => (
          <UserAccessModal
            leaving={leaving}
            initialMode={accessModalInitialMode}
            googleFirst={accessModalGoogleFirst}
            onClose={() => setShowAccessModal(false)}
            onAuthenticated={(authenticatedUser) => {
              setShowAccessModal(false);
              handleAuthenticated(authenticatedUser);
            }}
          />
        )}
      </PopupPresence>

      <ProfileIntroModal
        open={showProfileIntro && screen === 'DASHBOARD'}
        onClose={closeProfileIntro}
      />

      <LaboboIntroModal
        open={showLaboboIntro && !showProfileIntro && screen === 'DASHBOARD'}
        onClose={closeLaboboIntro}
        onTalk={talkToLabobo}
      />

      {screen !== 'QUIZ' && <AssistantWidget teaserAllowed={screen === 'SETUP' && !user} />}

      {/* Discreet Editorial Footer */}
      {/* Pendant une simulation : footer sans liens, pour ne pas offrir une sortie
          vers la landing en plein test. */}
      <Footer
        minimal={screen === 'QUIZ'}
        onNavigateHome={handleHome}
        onOpenPrivacy={handleOpenPrivacy}
      />
    </div>
    </StackChoiceProvider>
  );
}