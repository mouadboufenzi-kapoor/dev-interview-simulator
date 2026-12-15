import { useEffect, useState } from 'react';
import type {
  Category,
  ChallengeType,
  DifficultyLevel,
  Skill,
  StartSimulationRequest,
} from '../types';
import { SETUP_MODES } from '../types';
import { simulationApi } from '../api/simulationApi';
import { trackEvent } from '../api/events';
import { SetupProfileStep } from './SetupProfileStep';
import { SetupConfigStep } from './SetupConfigStep';
import type { Profile } from '../api/profileApi';
import type { ActiveProfile } from '../api/activeProfile';

interface Props {
  onStart: (request: StartSimulationRequest) => void;
  onLogin: () => void;
  loading: boolean;
  activeMode?: ChallengeType;
  initialCategoryIds?: number[];
  initialSkillIds?: number[];
  skipProfileSelection?: boolean;
  showProfileSelection?: boolean;
  initialDifficulty?: DifficultyLevel;
  accountDifficulty?: DifficultyLevel;
  activeProfileId?: number;
  activeProfileCode?: string;
  profiles: Profile[];
  allowedTypes?: string[];
  onSelectProfile: (profile: ActiveProfile) => boolean | Promise<boolean>;
  onOpenProfilePicker: () => void;
  profilesReady: boolean;
  onBack: () => void;
  isGuest: boolean;
  onConfigurationChange?: (showConfiguration: boolean) => void;
}
export const SetupScreen = ({
  onStart,
  onLogin,
  loading,
  activeMode,
  initialCategoryIds,
  initialSkillIds,
  initialDifficulty,
  accountDifficulty,
  showProfileSelection,
  activeProfileId,
  activeProfileCode,
  profiles,
  allowedTypes,
  onSelectProfile,
  onOpenProfilePicker,
  profilesReady,
  onBack,
  isGuest,
  onConfigurationChange,
}: Props) => {
  const [showConfiguration, setShowConfiguration] = useState(
    Boolean(initialDifficulty) || (!isGuest && !showProfileSelection)
  );

  // Le bandeau des profils de App.tsx ne doit apparaître que hors configuration.
  useEffect(() => {
    onConfigurationChange?.(showConfiguration);
  }, [showConfiguration, onConfigurationChange]);
  const [selectedMode, setSelectedMode] = useState<ChallengeType>(
    activeMode || 'SITUATIONAL_QCM'
  );
  const [selectedDifficulty, setSelectedDifficulty] = useState<DifficultyLevel>(
    initialDifficulty ?? accountDifficulty ?? 'JUNIOR'
  );
  const [difficultyTouched, setDifficultyTouched] = useState(false);
  const [categories, setCategories] = useState<Category[]>([]);
  const [skills, setSkills] = useState<Skill[]>([]);
  const [selectedCategoryIds, setSelectedCategoryIds] = useState<number[]>(initialCategoryIds ?? []);
  const [selectedSkillIds, setSelectedSkillIds] = useState<number[]>(initialSkillIds ?? []);
  const [isLoadingTopics, setIsLoadingTopics] = useState(false);
  const [topicsError, setTopicsError] = useState<string | null>(null);

  // Le niveau du compte arrive parfois après le rendu : on présélectionne
  // alors sa difficulté, sauf si l'utilisateur a déjà choisi la sienne.
  useEffect(() => {
    if (initialDifficulty || difficultyTouched || !accountDifficulty) return;
    setSelectedDifficulty(accountDifficulty);
  }, [accountDifficulty, initialDifficulty, difficultyTouched]);

  const modeAllowed = !allowedTypes || allowedTypes.length === 0
    || allowedTypes.includes(selectedMode);
  const effectiveMode = modeAllowed
    ? selectedMode
    : SETUP_MODES.find((mode) => allowedTypes?.includes(mode)) ?? selectedMode;

  useEffect(() => {
    if (!profilesReady) return;
    let isMounted = true;

    const loadTopics = async () => {
      setIsLoadingTopics(true);
      setTopicsError(null);

      try {
        let categoryData: Category[];
        let skillData: Skill[];
        if (activeProfileId !== undefined) {
          try {
            // Toutes les technologies du profil, tous niveaux confondus : la
            // liste ne doit pas se réduire quand on change de niveau ou de mode
            // (chaque techno n'apparaît qu'une fois, le backend dédoublonne).
            const topics = await simulationApi.getProfileTopics(activeProfileId);
            categoryData = topics.categories;
            skillData = topics.skills;
          } catch {
            const [fallbackCategories, fallbackSkills] = await Promise.all([
              simulationApi.getCategories(),
              simulationApi.getSkills(),
            ]);
            categoryData = fallbackCategories;
            skillData = fallbackSkills;
          }
        } else {
          const [loadedCategories, loadedSkills] = await Promise.all([
            simulationApi.getCategories(),
            simulationApi.getSkills(),
          ]);
          categoryData = loadedCategories;
          skillData = loadedSkills;
        }

        if (isMounted) {
          setCategories(categoryData);
          setSkills(skillData);
          setSelectedCategoryIds((current) =>
            current.filter((id) => categoryData.some((category) => category.id === id))
          );
          setSelectedSkillIds((current) =>
            current.filter((id) => skillData.some((skill) => skill.id === id))
          );
        }
      } catch {
        if (isMounted) {
          setTopicsError('Les technologies et sujets ne sont pas disponibles pour le moment.');
        }
      } finally {
        if (isMounted) {
          setIsLoadingTopics(false);
        }
      }
    };

    loadTopics();

    return () => {
      isMounted = false;
    };
  }, [activeProfileId, profilesReady]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onStart({
      mode: effectiveMode,
      difficulty: selectedDifficulty,
      categoryIds: selectedCategoryIds.length > 0 ? selectedCategoryIds : undefined,
      skillIds: selectedSkillIds.length > 0 ? selectedSkillIds : undefined,
    });
  };

  const toggleCategory = (categoryId: number) => {
    setSelectedCategoryIds((current) =>
      current.includes(categoryId)
        ? current.filter((id) => id !== categoryId)
        : [...current, categoryId]
    );
  };

  const toggleSkill = (skillId: number) => {
    setSelectedSkillIds((current) =>
      current.includes(skillId)
        ? current.filter((id) => id !== skillId)
        : [...current, skillId]
    );
  };

  const clearTopics = () => {
    setSelectedCategoryIds([]);
    setSelectedSkillIds([]);
  };

  // Même mécanisme que App.tsx : sur mobile, un défilement lancé avant le  // remplacement de l'écran est parfois abandonné par le navigateur — on le  // rejoue juste après le rendu, en défilement instantané.  const scrollToTopAfterRender = () => {
    window.requestAnimationFrame(() => {
      window.scrollTo({ top: 0, behavior: 'auto' });
    });
  };  // Clic sur une carte profil (ou son bouton « Commencer ») → navigation
  // immédiate vers la configuration, en haut de la page.
  const handleBackToHome = () => {
    setShowConfiguration(false);
    scrollToTopAfterRender();
    if (!showProfileSelection) onBack();
  };  

  if (!showConfiguration) {
    return (
      <SetupProfileStep
        key="profiles"
        isGuest={isGuest}
        onLogin={onLogin}
        profiles={profiles} profilesReady={profilesReady}
        activeProfileCode={activeProfileCode}
        onSelectProfile={onSelectProfile}
        onPlacement={(profile) => onStart({
          mode: 'SITUATIONAL_QCM',
          placement: true,
          profileId: profile.id,
        })}
        onPersonalize={() => {
          trackEvent('config_personalize_opened', {});
          setShowConfiguration(true);
          scrollToTopAfterRender();
        }}
        onOpenProfilePicker={onOpenProfilePicker}
      />
    );
  }

  // Si placement=true, on va directement en configuration sans afficher
  // le profil si skipProfileSelection est vrai, ou on saute directement
  // vers la config. Sinon comportement normal.  

  return (
    <SetupConfigStep
      key="config"
      loading={loading}
      onSubmit={handleSubmit}
      onBack={handleBackToHome}
      selectedMode={effectiveMode}
      onSelectMode={setSelectedMode}
      allowedTypes={allowedTypes}
      selectedDifficulty={selectedDifficulty}
      onSelectDifficulty={(difficulty) => {
        setDifficultyTouched(true);
        setSelectedDifficulty(difficulty);
      }}
      topics={{
        categories,
        skills,
        selectedCategoryIds,
        selectedSkillIds,
        onToggleCategory: toggleCategory,
        onToggleSkill: toggleSkill,
        onClear: clearTopics,
        loading: isLoadingTopics,
        error: topicsError,
      }}
    />
  );
};

