/**
 * Bandeau plat sous la navbar : liste les profils réellement proposés par l'API
 * (même filtre que /profiles). Desktop : ligne statique complète.
 * Mobile/tablette : défilement horizontal continu, sans retour à la ligne.
 */
import { Fragment } from 'react';
import type { Profile } from '../api/profileApi';

const TEXT_CLASS =
  'font-mono text-[9px] font-medium uppercase leading-none tracking-[0.08em] text-text/80 md:text-[10px]';

const SKELETON_WIDTHS = ['w-16', 'w-20', 'w-14', 'w-16', 'w-24', 'w-16'];

const RibbonSkeleton = ({ mobile = false }: { mobile?: boolean }) => (
  <span aria-hidden="true" className="flex items-center gap-x-2">
    {(mobile ? SKELETON_WIDTHS.slice(0, 4) : SKELETON_WIDTHS).map((width, index) => (
      <span
        key={index}
        className={`h-2.5 ${width} shrink-0 animate-pulse rounded-full bg-text/20`}
      />
    ))}
  </span>
);

const Names = ({
  profiles,
  trailingSeparator = false,
}: {
  profiles: Profile[];
  trailingSeparator?: boolean;
}) => (
  <span className={`flex items-center gap-x-2 ${TEXT_CLASS}`}>
    {profiles.map((profile, index) => (
      <Fragment key={profile.id}>
        {index > 0 && (
          <span aria-hidden="true" className="text-accent">
            ·
          </span>
        )}
        <span>{profile.name}</span>
      </Fragment>
    ))}
    {trailingSeparator && (
      <span aria-hidden="true" className="text-accent">
        ·
      </span>
    )}
  </span>
);

export const ProfileRibbon = ({
  profiles,
  loading = false,
}: {
  profiles: Profile[];
  loading?: boolean;
}) => {
  // Le bandeau est rendu dès le premier paint, même sans profils : sinon il
  // apparaît une fois /api/profiles chargé et pousse toute la page vers le bas.
  const empty = profiles.length === 0;
  // Même classe de texte que les noms : la hauteur du bandeau ne bouge pas.
  const placeholder = (
    <span aria-hidden="true" className={TEXT_CLASS}>
      &nbsp;
    </span>
  );

  return (
    <div className="w-full bg-selected">
      {loading ? (
        <>
          <div
            role="status"
            aria-live="polite"
            className="mx-auto hidden max-w-6xl items-center justify-center overflow-hidden whitespace-nowrap px-3 py-1 sm:px-6 lg:flex"
          >
            <span className="sr-only">Chargement des profils…</span>
            <RibbonSkeleton />
          </div>
          <div
            role="status"
            aria-live="polite"
            className="overflow-hidden px-3 py-1 sm:px-6 lg:hidden"
          >
            <span className="sr-only">Chargement des profils…</span>
            <RibbonSkeleton mobile />
          </div>
        </>
      ) : (
        <>
          <p
            className={`mx-auto hidden max-w-6xl flex-nowrap items-center justify-center gap-x-2 overflow-hidden whitespace-nowrap px-3 py-1 sm:px-6 lg:flex ${TEXT_CLASS}`}
          >
            {empty ? placeholder : <Names profiles={profiles} />}
          </p>
          <div className="overflow-hidden px-3 py-1 sm:px-6 lg:hidden">
            {empty ? (
              placeholder
            ) : (
              <div className="profile-ribbon-track flex w-max items-center gap-x-2">
                <Names profiles={profiles} trailingSeparator />
                <span aria-hidden="true" className="flex">
                  <Names profiles={profiles} trailingSeparator />
                </span>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
};
