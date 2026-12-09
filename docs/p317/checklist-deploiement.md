1. V47 (et toute migration en attente) commitée et poussée AVANT toute action ; après le push, reconstruire l'image backend et vérifier qu'elle embarque `db/migration/V47__restrict_devops_cloud_to_qcm.sql` (l'image du 8 déc. ne l'a pas).
2. Supabase : snapshot ou pg_dump complet horodaté AVANT toute action, vérifié restaurable et conservé hors ligne.
3. Render : poser APP_PROFILES_MULTIENABLED=false et APP_PROFILES_MINQUESTIONSPERCELL=20 AVANT le push et le déploiement du code.
4. Déployer le backend seul ; vérifier dans les logs Flyway « Successfully applied » et success=t jusqu'à V47.
5. Coller docs/p317/controles-prod.sql dans l'éditeur Supabase : checksums V41–V47 identiques aux locaux, profils présents.
6. Vérifier GET /api/admin/profiles : les 5 profils en [\"SITUATIONAL_QCM\"], DEVELOPER vide, aucun autre type.
7. Vérifier GET /api/profiles : DEVELOPER seul visible tant que le flag est false, aucun bouton de lancement pour les autres profils.
8. Lancer le backfill d'identité sur la cible (POST /api/admin/challenges/backfill-identity) : il génère des identifiants `legacy-<id>` calculés sur les ids de la base courante — ne jamais rejouer un dump d'une autre base sans vérifier les collisions ; les questions créées par l'admin portent `admin-<uuid>` et n'entrent pas en collision avec elles.
9. Exporter les identifiants admin de la cible et lancer le transfert avec --dry-run-only ; rapport sans erreur, types QCM seuls.
10. Relancer sans --dry-run-only : config réellement appliquée, puis questions par lots ; mesurer chaque lot (taille, prévu/créé/doublons/erreurs) et la durée totale.
11. Coupure pendant le transport : ne pas repartir de zéro ; relancer la même commande (reprise via state.json) et ne réserver --no-resume qu'à la preuve d'idempotence.
12. Contrôler la couverture par cellule dans docs/p317/report.md : comptes source = cible, chaque cellule ≥ APP_PROFILES_MINQUESTIONSPERCELL.
13. Vérifier qu'aucune question non QCM n'a été transférée et que les comptes par profil correspondent au manifest.
14. Déployer le frontend ensuite, avec le même commit que le backend ; vérifier le parcours invité et la configuration.
15. Activer les profils UN PAR UN (PATCH /api/admin/profiles/{id}/active?active=true) après contrôle de leur couverture ; après chaque activation, GET /api/profiles doit gagner exactement un profil.
16. Pour chaque profil activé, lancer un QCM par difficulté proposée par /api/profiles/{id}/topics : aucun 422, 10 questions attendues, catégories non vides.
17. Passer APP_PROFILES_MULTIENABLED=true EN DERNIER, redémarrer le backend, vérifier les profils visibles et sélectionnables.
18. Surveiller 24 h : taux de 422, erreurs 5xx, latence des listings, coût des requêtes.
19. Échec migration ou checksum : arrêter, restaurer le snapshot Supabase, redéployer la version précédente.
20. Échec transfert : garder le flag false, ne rien activer ; relancer avec state.json (reprise) ou --dry-run-only après correction.
21. Échec couverture/types : désactiver les profils concernés (active=false), garder le flag false et corriger avant reprise.
22. Échec frontend : redéployer la version précédente ; le backend seul reste compatible et le flag false neutralise les profils.
23. Retour arrière complet : flag false, profils désactivés, puis restauration Supabase si des données ont été altérées.
24. Limite connue du dry-run : --dry-run-only n'applique pas la configuration, donc la comparaison par cellule échoue en 400 « Profil(s) inconnu(s) » côté cible ; le dry-run ne valide que le volume et les relations, la comparaison n'est fiable qu'après le run réel.
25. Répétition locale sur PostgreSQL 18 : monter le volume sur /var/lib/postgresql et non /var/lib/postgresql/data, sinon le conteneur refuse de démarrer.
