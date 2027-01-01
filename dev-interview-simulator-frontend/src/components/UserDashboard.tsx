import { useEffect, useRef, useState } from 'react';
import { ArrowRight, ChevronDown, Settings } from 'lucide-react';
import { Button } from './common/Button';
import type { AuthUser } from './UserAccessModal';
import { userStatsApi } from '../api/userStatsApi';
import type { UserStats } from '../api/userStatsApi';
import { profileApi } from '../api/profileApi';
import type { ProfileLevel } from '../api/profileApi';
import type { DifficultyLevel, UserLevelProgress } from '../types';
import { ProfileSwitcher } from './ProfileSwitcher';
import { UserDashboardDailyChallenge } from './UserDashboardDailyChallenge';
import { UserDashboardLevel } from './UserDashboardLevel';
import { UserDashboardProfile } from './UserDashboardProfile';
import { UserDashboardSkills } from './UserDashboardSkills';
import { UserDashboardWeakPoints } from './UserDashboardWeakPoints';
import { UserDashboardSimulations } from './UserDashboardSimulations';
import { UserDashboardSkeleton } from './UserDashboardSkeleton';

const MOBILE_MAX_WIDTH_QUERY = '(max-width: 767px)';

interface Props {
  user: AuthUser;
  activeProfileName?: string;
  activeProfileId?: number;
  availableProfileCount: number;
  onSwitchProfile: (profileId: number) => Promise<boolean>;
  onAddProfile: () => void;
  onStartSimulation: () => void;
  onStartAtLevel: (difficulty: DifficultyLevel) => void;
  onRevise?: (filters: { categoryIds?: number[]; skillIds?: number[] }) => void;
  onOpenResult?: (simulationId: number) => void;
}

export const UserDashboard = ({
  user,
  activeProfileName,
  activeProfileId,
  availableProfileCount,
  onSwitchProfile,
  onAddProfile,
  onStartSimulation,
  onStartAtLevel,
  onRevise,
  onOpenResult,
}: Props) => {
  const triggerRef = useRef<HTMLButtonElement | null>(null);
  const [stats, setStats] = useState<UserStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);
  const [simPage, setSimPage] = useState(0);
  const [level, setLevel] = useState<UserLevelProgress | null>(null);
  const [levelLoading, setLevelLoading] = useState(true);
  const [levelError, setLevelError] = useState(false);
  const [isMobile, setIsMobile] = useState(() => window.matchMedia(MOBILE_MAX_WIDTH_QUERY).matches);
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [profileLevels, setProfileLevels] = useState<ProfileLevel[]>([]);
  const [levelsLoading, setLevelsLoading] = useState(false);
  const [switcherError, setSwitcherError] = useState<string | null>(null);
  const [switchingId, setSwitchingId] = useState<number | null>(null);

  useEffect(() => {
    const query = window.matchMedia(MOBILE_MAX_WIDTH_QUERY);
    const handleChange = () => setIsMobile(query.matches);
    query.addEventListener('change', handleChange);
    return () => query.removeEventListener('change', handleChange);
  }, []);

  useEffect(() => {
    let isMounted = true;
    setLoading(true);
    setError(false);
    userStatsApi.getStats(simPage)
      .then(data => {
        if (isMounted) setStats(data);
      })
      .catch(() => {
        if (isMounted) setError(true);
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });
    return () => {
      isMounted = false;
    };
  }, [simPage]);

  useEffect(() => {
    let isMounted = true;
    setLevelLoading(true);
    setLevelError(false);
    userStatsApi.getLevel()
      .then(data => {
        if (isMounted) setLevel(data);
      })
      .catch(() => {
        if (isMounted) setLevelError(true);
      })
      .finally(() => {
        if (isMounted) setLevelLoading(false);
      });
    return () => {
      isMounted = false;
    };
  }, []);

  const openSwitcher = () => {
    setSwitcherOpen(true);
    setSwitcherError(null);
    setLevelsLoading(true);
    profileApi.getProfileLevels()
      .then((levels) => setProfileLevels(levels))
      .catch(() => setSwitcherError('Impossible de charger les profils. Réessayez.'))
      .finally(() => setLevelsLoading(false));
  };

  const handleSelectProfileLevel = async (profile: ProfileLevel) => {
    if (switchingId !== null) return;
    setSwitcherError(null);
    setSwitchingId(profile.profileId);
    const switched = await onSwitchProfile(profile.profileId);
    setSwitchingId(null);
    if (switched) {
      setSwitcherOpen(false);
      return;
    }
    setSwitcherError('Impossible de changer de profil. Veuillez réessayer.');
  };

  const initialLoading = (loading && stats === null) || (levelLoading && level === null);

  return (
    <div className="w-full max-w-5xl mx-auto space-y-5 py-1 sm:space-y-6 sm:py-2">
      {/* Accueil : profil actif + CTA principal */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <UserDashboardProfile
          user={user}
          profileName={activeProfileName}
          action={availableProfileCount >= 2 ? (
            <div className="relative">
              <button
                ref={triggerRef}
                type="button"
                onClick={openSwitcher}
                aria-label="Changer de profil"
                title="Changer de profil"
                className="flex h-8 items-center gap-1.5 rounded-[var(--radius)] border-2 border-[var(--color-cta-border)] bg-[var(--color-cta-bg)] px-2 text-[11px] font-semibold text-[var(--color-cta-text)] shadow-[2px_2px_0_#ff5a2f] transition hover:-translate-x-[1px] hover:-translate-y-[1px] hover:shadow-[4px_4px_0_#ff5a2f] active:translate-x-[3px] active:translate-y-[3px] active:shadow-none"
              >
                <Settings className="h-3.5 w-3.5" />
                Profils
                <ChevronDown className="h-3 w-3" />
              </button>
              <ProfileSwitcher
                open={switcherOpen}
                anchorRef={triggerRef}
                profiles={profileLevels}
                activeProfileId={activeProfileId}
                loading={levelsLoading}
                error={switcherError}
                switchingId={switchingId}
                onClose={() => setSwitcherOpen(false)}
                onSelect={handleSelectProfileLevel}
                onAddProfile={() => {
                  setSwitcherOpen(false);
                  onAddProfile();
                }}
              />
            </div>
          ) : null}
        />
        <Button
          type="button"
          variant="primary"
          onClick={onStartSimulation}
          rightIcon={<ArrowRight className="h-4 w-4" />}
          className="w-full justify-center sm:w-auto"
        >
          Nouvelle simulation
        </Button>
      </div>

      {initialLoading ? (
        <UserDashboardSkeleton />
      ) : (
        <>
          {isMobile && <UserDashboardDailyChallenge compact />}

          <div className="grid gap-5 md:grid-cols-2 md:items-stretch md:gap-6">
            <div className="md:h-full">
              <UserDashboardLevel
                level={level}
                loading={levelLoading}
                error={levelError}
                stats={stats}
                statsLoading={loading}
                statsError={error}
                onStartAtLevel={onStartAtLevel}
              />
            </div>
            {!isMobile && (
              <div className="md:h-full">
                <UserDashboardDailyChallenge compact={false} />
              </div>
            )}
          </div>


          {/* Desktop : Compétences + À travailler côte à côte ; mobile : empilés */}
          <div className="grid gap-5 md:grid-cols-2 md:gap-6">
            {stats && !loading && !error && stats.totalAnswers > 0 && (
              <div className="order-1 md:order-2">
                <UserDashboardWeakPoints weakPoints={stats.weakPoints} onRevise={onRevise} isMobile={isMobile} />
              </div>
            )}

            {stats && !loading && !error && (stats.byCategory.length > 0 || (stats.bySkill?.length ?? 0) > 0) && (
              <div className="order-2 md:order-1">
                <UserDashboardSkills byCategory={stats.byCategory} bySkill={stats.bySkill ?? []} isMobile={isMobile} />
              </div>
            )}
          </div>

          <UserDashboardSimulations
            stats={stats}
            loading={loading}
            onOpenResult={onOpenResult}
            page={simPage}
            onPageChange={setSimPage}
          />
        </>
      )}
    </div>
  );
};
