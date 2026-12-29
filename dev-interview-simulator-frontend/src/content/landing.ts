/**
 * Contenu éditorial de la landing visiteur.
 * Aucun texte de section n'est écrit dans les composants : ils bouclent sur ces tableaux.
 */

export interface HowItWorksStep {
  id: string;
  title: string;
  description: string;
}

export interface Testimonial {
  id: string;
  text: string;
  firstName: string;
  role: string;
}

/**
 * Témoignages réels uniquement : un élément dont un champ contient le marqueur
 * ci-dessous n'est jamais affiché (aucun faux avis en production).
 */
export const TESTIMONIAL_PLACEHOLDER = 'À REMPLACER';

export const TESTIMONIALS: readonly Testimonial[] = [
  {
    id: 'ilias',
    text:
      'Ça m\'a fait progresser sur la préparation des entretiens, surtout sur Java. Les mises en situation ressemblent vraiment aux questions qu\'on me pose en entretien.',
    firstName: 'Ilias Z.',
    role: 'Développeur full stack',
  },
  {
    id: 'lea',
    text:
      'Une application très sympa pour ceux qui arrivent dans le métier. Je viens de me reconvertir en dev et je trouve ça très intéressant pour s\'entraîner.',
    firstName: 'Léa G.',
    role: 'Développeuse web en reconversion',
  },
];

export interface FaqItem {
  id: string;
  question: string;
  answer: string;
}

export const FAQ_ITEMS: readonly FaqItem[] = [
  {
    id: 'compte',
    question: 'Faut-il créer un compte ?',
    answer:
      'Non : le test de niveau se fait sans inscription. Un compte gratuit sert à sauvegarder tes résultats et suivre ta progression.',
  },
  {
    id: 'contenu',
    question: 'Combien de questions dans la base ?',
    answer:
      "Plus de 15 000 questions et mises en situation, enrichies chaque jour : le contenu grandit en permanence, donc tu ne retombes jamais sur les mêmes questions.",
  },
  {
    id: 'profils',
    question: 'Quels profils sont disponibles ?',
    answer:
      'Six profils : Développeur, DevOps & Cloud, Cybersécurité, Data Science, Chef de projet IT et AI Engineer.',
  },
  {
    id: 'resultats',
    question: 'Mes résultats sont-ils sauvegardés ?',
    answer: 'Oui, avec un compte gratuit.',
  },
];

export interface AssistantReply {
  id: string;
  question: string;
  answer: string;
}

/**
 * Description du profil DEVELOPER : l'API renvoie un texte générique, on précise
 * le stack et l'ouverture aux autres technos (même longueur que les autres).
 */
export const DEVELOPER_PROFILE_DESCRIPTION =
  "Java, Spring Boot, API REST : le socle du back-end. Tu peux configurer ton entraînement sur d'autres technos.";

export const ASSISTANT_WELCOMES = [
  "Salut, moi c'est Labobo 😏 Six questions, quatre minutes, et je te dis si tu passes ou pas. Cap ?",
  "Salut, moi c'est Labobo 🧐 Lance une simulation, et à la fin je te dis franchement si t'as le niveau.",
  "Moi c'est Labobo 👀 Fais un QCM, et je te dirai si un recruteur t'aurait gardé. Sans filtre.",
  'Salut 🎯 Moi, je juge. Passe un test, et je te dis honnêtement si tu passerais l\'entretien.',
  'Labobo, recruteur sans filtre 🔥 Tu fais le test, moi je te dis la vérité à la fin. Deal ?',
] as const;

export const LABOBO_TEASER_MOBILE_TEXT = 'Psst… je te juge ? 👀';

export const LABOBO_TEASER_TEXT = 'Tu te crois prêt pour un entretien ? Prouve-le 😏';

export const ASSISTANT_ACTION_PREPARE = "Aide-moi à préparer mon entretien technique.";
export const ASSISTANT_ACTION_MISTAKES = 'Explique-moi mes dernières erreurs.';

export const ASSISTANT_WELCOME_SIGNED_IN =
  "Te revoilà 😏 On refait un test pour voir si t'as progressé, ou tu veux savoir où t'en es ?";

export const ASSISTANT_WELCOME_BACK =
  "Re 👋 Ton verdict est derrière toi. Maintenant, sers-toi de moi : une notion pas claire, une question d'entretien à préparer, un conseil pour le jour J, demande-moi.";

export const ASSISTANT_THINKING_WORDS: readonly string[] = [
  'Labobo réfléchit',
  'Encore un instant',
];

export const ASSISTANT_REPLIES: readonly AssistantReply[] = [
  {
    id: 'profil',
    question: 'Quel profil choisir ?',
    answer:
      'Choisis celui qui correspond au poste que tu vises : Développeur, DevOps & Cloud, Cybersécurité, Data Science, Chef de projet IT ou AI Engineer.',
  },
  {
    id: 'fonctionnement',
    question: 'Comment ça marche ?',
    answer:
      "Tu choisis un profil, tu fais un test de 6 questions sans inscription, puis tu t'entraînes sur une base de plus de 15 000 questions et mises en situation, enrichie chaque jour.",
  },
  {
    id: 'contenu',
    question: 'Combien de questions ?',
    answer:
      "Plus de 15 000 questions et mises en situation, enrichies chaque jour : la base grandit en permanence, donc les questions changent d'une session à l'autre.",
  },
  {
    id: 'niveaux',
    question: 'Quels niveaux ?',
    answer:
      "Trois niveaux : Junior, Intermédiaire et Avancé. Le test de 6 questions te situe sur cette échelle, puis tu peux t'entraîner sur le niveau au-dessus pour progresser.",
  },
  {
    id: 'gratuit',
    question: 'Est-ce gratuit ?',
    answer:
      "Le test de niveau est gratuit et sans inscription. La création d'un compte est gratuite aussi.",
  },
];

export const HOW_IT_WORKS_STEPS: readonly HowItWorksStep[] = [
  {
    id: 'profil',
    title: 'Choisis ton profil',
    description: 'Développeur, cloud, cybersécurité… sélectionne celui que tu vises.',
  },
  {
    id: 'test',
    title: 'Teste ton niveau',
    description: '6 questions, 4 minutes, sans inscription.',
  },
  {
    id: 'progression',
    title: 'Progresse',
    description:
      'Corrige tes points faibles et suis ta progression avec un compte gratuit.',
  },
];
