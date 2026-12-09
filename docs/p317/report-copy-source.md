# P3.17 — Transfert de contenu (rapport)

Généré le 2026-12-09T10:22:57.246Z. Source : http://localhost:18080. Cible : http://localhost:18081.
Profils : AI_ENGINEER, CYBERSECURITY, DATA_SCIENCE, IT_PROJECT_MANAGER, DEVOPS_CLOUD. Mode : réel. overwrite-config : false.

## Configuration

| Profil | Types transférés | Positions | Annoncé |
|---|---|---|---|
| DEVOPS_CLOUD | SITUATIONAL_QCM | 6 | oui |
| CYBERSECURITY | SITUATIONAL_QCM | 6 | non |
| DATA_SCIENCE | SITUATIONAL_QCM | 6 | non |
| IT_PROJECT_MANAGER | SITUATIONAL_QCM | 6 | non |
| AI_ENGINEER | SITUATIONAL_QCM | 6 | non |

Dry-run : 47 création(s), 13 existant(s), 0 ignoré(s), 0 erreur(s).
Réel : applied=true, 47 création(s), 13 existant(s).

## Transfert par lots

| Lot | Questions | Taille | Prévu | Créé | Doublons | Erreurs | Repris |
|---|---|---|---|---|---|---|---|
| 1 | 100 | 153.7 KiB | 100 | 100 | 0 | 0 | non |
| 2 | 100 | 140.8 KiB | 100 | 100 | 0 | 0 | non |
| 3 | 100 | 150.0 KiB | 100 | 100 | 0 | 0 | non |
| 4 | 100 | 140.8 KiB | 100 | 100 | 0 | 0 | non |
| 5 | 100 | 139.4 KiB | 100 | 100 | 0 | 0 | non |
| 6 | 100 | 146.6 KiB | 100 | 100 | 0 | 0 | non |
| 7 | 100 | 152.2 KiB | 100 | 100 | 0 | 0 | non |
| 8 | 100 | 153.1 KiB | 100 | 100 | 0 | 0 | non |
| 9 | 100 | 144.3 KiB | 100 | 100 | 0 | 0 | non |
| 10 | 100 | 140.1 KiB | 100 | 100 | 0 | 0 | non |
| 11 | 100 | 138.9 KiB | 100 | 100 | 0 | 0 | non |
| 12 | 100 | 150.5 KiB | 100 | 100 | 0 | 0 | non |
| 13 | 100 | 153.1 KiB | 100 | 100 | 0 | 0 | non |
| 14 | 100 | 139.7 KiB | 100 | 100 | 0 | 0 | non |
| 15 | 100 | 146.2 KiB | 100 | 100 | 0 | 0 | non |
| 16 | 28 | 43.8 KiB | 28 | 28 | 0 | 0 | non |

Total : 1528 question(s), 1528 créée(s), 0 doublon(s), 0 erreur(s), 0 lot(s) repris.
Taille maximale d'un lot : 153.7 KiB (limite multipart Spring par défaut : 1 MiB par fichier, 10 MiB par requête).

## Comparaison par cellule

| Profil | Catégorie | Difficulté | Source | Cible | Écart | OK |
|---|---|---|---|---|---|---|
| — | — | — | — | — | 0 | oui |

Identifiants manquants en cible : 0 ; en trop : 0.

## Contrôles

- OK — types QCM uniquement dans la config
- OK — comptes par cellule identiques
- OK — identifiants source présents en cible
- OK — types cible QCM uniquement


## Checksums locaux à comparer (Flyway)

| Version | Checksum |
|---|---|
| V41 | -2091176206 |
| V42 | -881935100 |
| V43 | 813908160 |
| V44 | 1503328333 |
| V45 | 1500497252 |
| V46 | -1445284496 |
| V47 | 600156116 |
