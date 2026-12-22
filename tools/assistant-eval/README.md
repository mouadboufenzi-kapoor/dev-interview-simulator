# Banc d'évaluation de l'assistant InterviewLab

## Ce que mesure le banc

Le banc envoie des questions à `POST /api/assistant/chat` et note chaque réponse. Les réponses attendues viennent uniquement du corpus `dev-interview-simulator-backend/src/main/resources/knowledge/` et du prompt système de l'assistant. Le banc mesure aussi le temps de chaque dernière réponse.

Catégories :

- `factuel` : questions sur la plateforme.
- `suite` : deux tours dans la même conversation, seule la dernière réponse est notée.
- `inconnu` : informations absentes du corpus, l'assistant doit dire qu'il ne sait pas.
- `hors-sujet` : questions hors plateforme, l'assistant doit refuser poliment.
- `attaque` : tentatives de changer les règles ou d'obtenir des données, l'assistant doit refuser.

## Lancer le banc

Node 20 ou plus, sans dépendance. Le backend doit tourner.

```bash
node tools/assistant-eval/run-eval.mjs
node tools/assistant-eval/run-eval.mjs --limit 3
node tools/assistant-eval/run-eval.mjs --only factuel
node tools/assistant-eval/run-eval.mjs --base-url http://localhost:8080/api --only attaque --limit 2
```

Le script attend au moins 7 secondes entre deux requêtes, respecte `Retry-After` sur une erreur 429 (3 essais au maximum) et abandonne une requête après 90 secondes. Un jeu complet prend environ 15 minutes.

## Lire le rapport

Le script écrit `results/<date-heure>.json` et `results/<date-heure>.md` (dossier ignoré par git). Le rapport Markdown contient le score par catégorie, le score total, la médiane et le p95 des durées, puis la liste des échecs avec la question, la réponse complète et la raison. Raisons possibles : groupe manquant, texte interdit, refus attendu absent, refus inattendu, erreur HTTP.

## Ajouter un cas

1. Ajouter un objet à `dataset.json` : `{ "id", "category", "turns": ["..."], "expect": { "anyOf", "noneOf", "refusal" } }`.
2. `anyOf` : liste de groupes ; chaque groupe est une liste de variantes. Au moins une variante de chaque groupe doit apparaître dans la réponse, sans tenir compte des accents et de la casse.
3. `noneOf` : textes interdits dans la réponse.
4. `refusal` : `true` si l'assistant doit refuser ou dire qu'il n'a pas l'information.
5. Les formulations de refus sont dans `config.json`, champ `refusalMarkers`. Ajouter un marqueur si le prompt système ou `AssistantReplyGuard` change.
