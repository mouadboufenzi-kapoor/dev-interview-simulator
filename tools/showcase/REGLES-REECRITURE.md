# Règles de réécriture des questions vitrine

## Choix

Dans chaque fichier source, garde seulement les 30 meilleures questions pour une vitrine (c'est la première chose qu'un visiteur voit) :

- une vraie question d'entretien technique, sur une notion classique du poste ;
- une situation concrète et réaliste, pas une question piège, pas de la mémoire pure (nom de commande, numéro de port, option obscure) ;
- des sujets variés : pas deux questions sur la même notion dans un même fichier ;
- le niveau de difficulté correspond vraiment à la case ;
- écarte une question dont la bonne réponse se devine sans connaissance technique, si tu ne peux pas la corriger avec les règles des options ci-dessous.

Réécris et peaufine uniquement ces 30-là. Le fichier `*-short.json` ne contient que les questions choisies.

## Réécriture

Tu raccourcis une question d'entretien technique pour qu'elle se lise confortablement sur un téléphone.
Règles absolues :
- même situation, même problème, même niveau de difficulté ; n'ajoute aucune information ;
- mêmes options, dans le même ordre ; l'option correcte reste exactement la même idée ;
- les options fausses restent plausibles pour un candidat qui hésite, sans indice dans la formulation ;
- mise en situation : 2 ou 3 phrases courtes, un seul problème, dans la limite de mots du niveau ;
- question : directe, dans la limite du niveau ;
- chaque option : une seule idée, sans justification, dans la limite du niveau ;
- explication : 2 ou 3 phrases, pourquoi la bonne réponse est bonne et le piège principal, dans la limite du niveau ;
- français naturel, vocabulaire d'entretien réel, pas de jargon décoratif.

Un fichier `*-short.json` contient le même tableau que le fichier source, sans le champ `correct` ni les limites.

## Options : aucune réponse ne doit se deviner par le bon sens

- Chaque option fausse est une action qu'un professionnel pourrait vraiment faire : une erreur fréquente, une solution qui marche ailleurs, une demi-solution, ou une bonne idée au mauvais moment. Jamais une option absurde, négligente ou dangereuse que personne ne choisirait (« ignorer le problème », « supprimer la production », « ne rien faire », « attendre que ça passe »).
- La bonne réponse ne se repère pas à sa forme : toutes les options ont une longueur proche (pas plus de 5 mots d'écart avec la plus courte), le même niveau de détail et la même structure grammaticale (si l'une commence par un verbe, toutes commencent par un verbe).
- Pas de mots absolus réservés aux options fausses (« toujours », « jamais », « uniquement », « tout ») ni de nuance réservée à la bonne (« si besoin », « en priorité », « après vérification »).
- Pas de reprise d'un mot de la question seulement dans la bonne réponse.
- Pas de « toutes les réponses » ni de « aucune des réponses ».
- Test final : un non-développeur qui lit les 4 options ne doit pas pouvoir éliminer plus d'une option sans connaissance technique. Sinon, réécris les options fausses. Tu as le droit de réécrire entièrement le contenu d'une option fausse, tant qu'elle reste fausse pour la même raison technique ; la bonne option garde exactement la même idée.
