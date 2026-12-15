# Sync3D — candidat PostgreSQL isolé (non déployé)

Branche `work/sync3d-reporting-postgres`, périmètre `com.sync30.sync3d`.
Ce prototype prépare une option de stockage durable sur une infrastructure commune. Le service existant, ses routes vidéo/wallet, sa clé Supabase, ses bases, le manifeste Android, Billing et le verrou release restent inchangés.

## Contrat et séparation

- Un DBA provisionne un stockage autorisé, **trois rôles NOLOGIN distincts** et des identités de connexion dédiées : owner sans connexion applicative; intake uniquement EXÉCUTION de `accept_report`; opérateur uniquement file, historique et décisions. Ne pas utiliser la clé Supabase service-role existante, un compte administrateur, une identité d'une autre application, ni transmettre une chaîne de connexion à Android.
- `isolated_schema.sql` ne doit être appliqué qu'à un environnement jetable dans cette phase; aucune connexion de production ni migration réellement exécutée. Le schéma, les objets, verrous, quotas et droits sont spécifiques à Sync3D. Ne pas exécuter un script sur une base partagée sans revue DBA du périmètre, test des rôles et sauvegarde.
- Contrat de réception : UUID v4, catégorie/surface autorisées, commentaire facultatif (500 caractères), version, HMAC quotidien de l'adresse client **calculé côté serveur de confiance**, jamais IP brute ou valeur fournie par le client. Les retours 201, 200 idempotent, 409 conflit, 429 quota, 400 invalide correspondent au récepteur local; 200/201 ne deviennent un accusé HTTP qu'après commit confirmé.
- L'accès intake ne peut lire aucune table ni utiliser les fonctions modérateur; l'opérateur ne peut pas altérer les tables directement et ne peut pas effacer de rapports. Les transitions et l'historique sont atomiques. Le quota pseudonymisé est borné et nettoyé à réception; la purge des signalements clôturés n'est pas activée en attendant une procédure preview/apply validée et une durée de conservation décidée.

## À valider avant tout branchement

1. Choisir et approuver un stockage durable dédié (rôle, schéma et connexion isolés ou base autonome) sur l'infrastructure mutualisée; vérifier les droits et l'absence de privilèges hérités.
2. Implémenter l'adaptateur HTTP dans une **branche non productive** de l'API commune, avant tout parseur générique: JSON strict et corps borné à 4 Kio, HTTPS, route exacte, provenance du proxy autorisée, HMAC indépendant, requêtes paramétrées, transactions courtes et timeouts, aucune journalisation d'IP/commentaire/jeton. Tester toutes les routes existantes et les échecs.
3. Développer et tester la procédure de purge à aperçu, la sauvegarde/restauration chiffrée, les limites anti-abus, la supervision et le traitement modérateur; ne pas collecter de fichiers, d'images ni de données d'autres applications.
4. Recette réelle depuis le binaire Play signé, audit réseau SDK, mise à jour Data Safety et politique de confidentialité. Ne pas déclarer ce prototype comme un service disponible ni lever la garde release.
5. Le candidat Billing reste distinct : identifiants Google Play Developer API limités au package, preuve du titulaire et transactions de test officielles restent nécessaires.

## CI jetable

`test_isolation.sql` vérifie les permissions réelles, les rapports invalides, l'idempotence, le conflit, les plafonds, la priorité et les transitions de l'opérateur. Le workflow PostgreSQL teste aussi des appels concurrents sur des connexions séparées. Toute donnée de test est artificielle; la base de CI est détruite à la fin.
