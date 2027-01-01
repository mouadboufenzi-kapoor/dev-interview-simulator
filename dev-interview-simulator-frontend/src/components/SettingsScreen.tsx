import { useEffect, useState } from 'react';
import { Trash2 } from 'lucide-react';
import type { AuthUser } from './UserAccessModal';
import { PageTitle } from './common/PageTitle';
import { AppAppearance } from './AppAppearance';
import { ProfileIcon } from './common/ProfileIcon';
import { SkeletonLines } from './common/Skeleton';
import { ACCOUNT_DELETION_WORD, accountApi, type Account } from '../api/accountApi';

interface Props {
  user: AuthUser;
  onAccountDeleted: () => void;
}

const initialsOf = (username: string) =>
  username
    .trim()
    .split(/[\s._-]+/)
    .filter(Boolean)
    .map((word) => word[0])
    .slice(0, 2)
    .join('')
    .toUpperCase();

const monthYear = new Intl.DateTimeFormat('fr-FR', { month: 'long', year: 'numeric' });

const card = 'rounded-none border-2 border-border bg-card p-5 shadow-elevated sm:p-6';
const chip = 'inline-flex items-center gap-1.5 border-2 border-border bg-bg px-2 py-1 font-mono text-[11px] font-bold text-text';

const Avatar = ({ account, username }: { account: Account | null; username: string }) => {
  const [broken, setBroken] = useState(false);
  if (account?.pictureUrl && !broken) {
    return (
      <img
        src={account.pictureUrl}
        alt=""
        referrerPolicy="no-referrer"
        onError={() => setBroken(true)}
        className="h-16 w-16 shrink-0 border-2 border-border object-cover sm:h-20 sm:w-20"
      />
    );
  }
  return (
    <span
      aria-hidden="true"
      className="flex h-16 w-16 shrink-0 items-center justify-center border-2 border-border bg-brand font-mono text-xl font-bold text-card shadow-[3px_3px_0_var(--color-accent)] sm:h-20 sm:w-20 sm:text-2xl"
    >
      {initialsOf(username) || '?'}
    </span>
  );
};

const DeleteAccount = ({ onDeleted }: { onDeleted: () => void }) => {
  const [open, setOpen] = useState(false);
  const [typed, setTyped] = useState('');
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const confirmed = typed.trim().toUpperCase() === ACCOUNT_DELETION_WORD;

  const close = () => {
    setOpen(false);
    setTyped('');
    setError(null);
  };

  const remove = async () => {
    if (!confirmed || deleting) return;
    setDeleting(true);
    setError(null);
    try {
      await accountApi.delete(typed.trim());
      onDeleted();
    } catch {
      setError("La suppression n'a pas abouti. Réessaie dans un instant.");
      setDeleting(false);
    }
  };

  return (
    <section aria-labelledby="delete-account-title" className="rounded-none border-2 border-danger bg-card p-5 sm:p-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 id="delete-account-title" className="text-lg font-bold text-text">
            Supprimer mon compte
          </h2>
          <p className="mt-1 text-sm text-muted">Ton compte et tout ton historique seront effacés définitivement.</p>
        </div>
        {!open && (
          <button
            type="button"
            onClick={() => setOpen(true)}
            className="inline-flex shrink-0 items-center justify-center gap-2 border-2 border-danger px-4 py-2.5 text-sm font-bold text-danger transition hover:bg-danger hover:text-card focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-danger focus-visible:ring-offset-2"
          >
            <Trash2 size={16} aria-hidden="true" />
            Supprimer
          </button>
        )}
      </div>

      {open && (
        <div className="mt-5 space-y-4 border-t-2 border-dashed border-danger/40 pt-5">
          <p className="text-sm text-text">
            Seront effacés : tes simulations, tes débriefs Labobo, tes niveaux, tes défis du jour et tes métiers.{' '}
            <strong>Impossible à annuler.</strong>
          </p>
          <label className="block">
            <span className="text-sm font-semibold text-text">
              Écris <span className="font-mono text-danger">{ACCOUNT_DELETION_WORD}</span> pour confirmer
            </span>
            <input
              type="text"
              value={typed}
              onChange={(event) => setTyped(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') void remove();
              }}
              autoComplete="off"
              autoCapitalize="characters"
              spellCheck={false}
              autoFocus
              className="mt-2 w-full border-2 border-border bg-bg px-3 py-2.5 font-mono text-sm text-text outline-none focus:border-danger"
            />
          </label>
          {error && (
            <p role="alert" className="text-sm font-semibold text-danger">
              {error}
            </p>
          )}
          <div className="flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
            <button
              type="button"
              onClick={close}
              disabled={deleting}
              className="border-2 border-border bg-card px-4 py-2.5 text-sm font-bold text-text transition hover:bg-bg disabled:opacity-60"
            >
              Annuler
            </button>
            <button
              type="button"
              onClick={() => void remove()}
              disabled={!confirmed || deleting}
              className="inline-flex items-center justify-center gap-2 border-2 border-border bg-danger px-4 py-2.5 text-sm font-bold text-card shadow-[3px_3px_0_var(--color-border)] transition disabled:cursor-not-allowed disabled:opacity-40 disabled:shadow-none"
            >
              <Trash2 size={16} aria-hidden="true" />
              {deleting ? 'Suppression…' : 'Supprimer définitivement'}
            </button>
          </div>
        </div>
      )}
    </section>
  );
};

export const SettingsScreen = ({ user, onAccountDeleted }: Props) => {
  const [account, setAccount] = useState<Account | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    accountApi
      .get()
      .then((data) => {
        if (active) setAccount(data);
      })
      .catch(() => undefined)
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const username = account?.username ?? user.username;
  const email = account?.email ?? user.email;
  const memberSince = account?.memberSince ? monthYear.format(new Date(account.memberSince)) : null;

  return (
    <div className="mx-auto w-full max-w-3xl space-y-5 py-1 sm:space-y-6 sm:py-2">
      <PageTitle size="hero-compact">Mon profil</PageTitle>

      <section aria-label="Mon compte" className={card}>
        <div className="flex items-center gap-4 sm:gap-5">
          <Avatar account={account} username={username} />
          <div className="min-w-0">
            <p className="truncate text-xl font-bold text-text sm:text-2xl">{username}</p>
            <p className="truncate text-sm text-muted">{email}</p>
          </div>
        </div>
        {loading ? (
          <SkeletonLines label="Chargement du compte" rows={1} className="mt-4" />
        ) : (
          account && (
            <div className="mt-4 flex flex-wrap gap-2">
              <span className={chip}>{account.signInMethod === 'GOOGLE' ? 'Connexion Google' : 'E-mail et mot de passe'}</span>
              {memberSince && <span className={chip}>Membre depuis {memberSince}</span>}
              <span className={chip}>
                {account.completedSimulations} simulation{account.completedSimulations > 1 ? 's' : ''} terminée
                {account.completedSimulations > 1 ? 's' : ''}
              </span>
            </div>
          )
        )}
      </section>

      {account && (
        <section aria-labelledby="my-profiles-title" className={card}>
          <h2 id="my-profiles-title" className="text-lg font-bold text-text">
            Mes métiers
          </h2>
          {account.profiles.length === 0 ? (
            <p className="mt-2 text-sm text-muted">Aucun métier choisi pour l'instant.</p>
          ) : (
            <ul className="mt-4 grid gap-3 sm:grid-cols-2">
              {account.profiles.map((profile) => (
                <li
                  key={profile.code}
                  className={`flex items-center gap-3 border-2 px-3.5 py-3 ${
                    profile.active ? 'border-accent shadow-[3px_3px_0_var(--color-accent)]' : 'border-border'
                  }`}
                >
                  <ProfileIcon code={profile.code} size={30} className="shrink-0 text-brand dark:text-text" />
                  <span className="min-w-0 flex-1 truncate font-semibold text-text">{profile.name}</span>
                  {profile.active && (
                    <span className="shrink-0 bg-accent px-1.5 py-0.5 font-mono text-[10px] font-bold uppercase text-card">
                      Actif
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      <AppAppearance />

      {user.role !== 'ADMIN' && <DeleteAccount onDeleted={onAccountDeleted} />}
    </div>
  );
};
