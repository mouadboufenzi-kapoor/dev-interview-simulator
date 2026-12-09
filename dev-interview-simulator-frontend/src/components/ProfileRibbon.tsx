/**
 * Bandeau plat sous la navbar : liste les profils réellement proposés par l'API
 * (même filtre que /profiles). Desktop : ligne statique complète.
 * Mobile/tablette : défilement horizontal continu, sans retour à la ligne.
 */
import { Fragment } from 'react';
import type { Profile } from '../api/profileApi';

const TEXT_CLASS =
  'font-mono text-[9px] font-bold uppercase tracking-[0.12em] text-text sm:text-[10px] md:text-[11px]';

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

export const ProfileRibbon = ({ profiles }: { profiles: Profile[] }) => {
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
    <div className="w-full border-b-2 border-border bg-selected">
      <p
        className={`mx-auto hidden max-w-6xl flex-nowrap items-center justify-center gap-x-2 overflow-hidden whitespace-nowrap px-3 py-1 sm:px-6 md:py-1.5 lg:flex ${TEXT_CLASS}`}
      >
        {empty ? placeholder : <Names profiles={profiles} />}
      </p>
      <div className="overflow-hidden px-3 py-1 sm:px-6 md:py-1.5 lg:hidden">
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
    </div>
  );
};
