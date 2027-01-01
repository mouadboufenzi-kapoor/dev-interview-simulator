import { BackButton } from './common/BackButton';
import { PageTitle } from './common/PageTitle';

interface Props {
  onBack: () => void;
}

const CONTACT_EMAIL = 'layali.mario12@gmail.com';

const SECTIONS: readonly { title: string; body: string }[] = [
  {
    title: 'En résumé',
    body:
      "On garde le strict nécessaire pour faire tourner l'app, on ne revend rien et on n'utilise pas tes données pour de la publicité. Si un point te chiffonne, écris-nous : on répond.",
  },
  {
    title: "Ce qu'on enregistre",
    body:
      "Sans compte : tes réponses au test, le temps passé et ton résultat, le temps de ta visite. Avec un compte : ton adresse e-mail, ton pseudo, ton mot de passe (stocké sous forme chiffrée, jamais en clair), ton profil actif et ton niveau estimé.",
  },
  {
    title: "Pourquoi on l'enregistre",
    body:
      "Pour te montrer ton bilan, suivre ta progression, te proposer des révisions sur tes points faibles et savoir quelles parties de l'app méritent d'être améliorées. Rien d'autre.",
  },
  {
    title: "Ce qu'on ne fait jamais",
    body:
      "Aucune revente de données, aucun partage avec des annonceurs, aucune revente de profil. On ne demande pas ton numéro de téléphone. L'assistant de la page d'accueil répond avec un modèle d'IA hébergé par InterviewLab. Tes messages servent à te répondre : ils sont conservés 24 heures pour suivre la conversation, puis supprimés. Pendant ce temps, ils peuvent être relus de façon anonyme, sans ton pseudo ni ton e-mail, pour améliorer l'assistant. N'y écris pas d'informations personnelles.",
  },
  {
    title: 'Sans compte',
    body:
      "Le test de niveau fonctionne sans inscription. Dans ce cas, tes simulations d'invité restent dans ton navigateur : elles ne sont pas rattachées à une identité et disparaissent si tu vides le stockage du site.",
  },
  {
    title: 'Combien de temps',
    body:
      "Tes résultats sont conservés tant que ton compte existe, pour que ta progression reste lisible. Tu peux supprimer ton compte toi-même, à tout moment, depuis la page Mon profil : ton compte, tes simulations, tes débriefs, tes niveaux et tes défis sont effacés immédiatement et définitivement.",
  },
  {
    title: 'Tes droits',
    body:
      "Tu peux demander à voir, corriger ou supprimer tes données, et t'opposer à leur traitement. Pour tout effacer, le plus rapide est le bouton « Supprimer mon compte » de la page Mon profil. Pour le reste, une seule adresse suffit, on traite la demande manuellement.",
  },
];

export const PrivacyPolicy = ({ onBack }: Props) => (
  <article className="mx-auto w-full max-w-3xl py-2 text-left md:py-4">
    <div className="flex items-center gap-3">
      <BackButton onClick={onBack} />
      <PageTitle size="hero-compact" className="min-w-0 text-[26px] sm:text-[34px] lg:text-[38px]">
        Politique de confidentialité
      </PageTitle>
    </div>
    <p className="mt-3 text-[15px] leading-[1.6] text-muted">
      Dernière mise à jour : janvier 2027.
    </p>

    <div className="mt-8 flex flex-col gap-6">
      {SECTIONS.map((section) => (
        <section key={section.title}>
          <h2 className="text-[18px] font-bold text-text">{section.title}</h2>
          <p className="mt-2 text-[15px] leading-[1.6] text-muted">{section.body}</p>
        </section>
      ))}

      <section>
        <h2 className="text-[18px] font-bold text-text">Nous écrire</h2>
        <p className="mt-2 text-[15px] leading-[1.6] text-muted">
          Pour toute question sur tes données :{' '}
          <a
            href={`mailto:${CONTACT_EMAIL}`}
            className="inline-flex min-h-11 items-center font-semibold text-text underline"
          >
            Contact
          </a>
        </p>
      </section>
    </div>
  </article>
);
