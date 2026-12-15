# Vérification Google Play côté serveur — candidat isolé, non déployé
Périmètre exclusif : `com.sync30.sync3d`, `sync3d_lifetime`, option `lifetime` (non consommable). Aucun changement du client Android actuel, aucune clé ni transaction réelle, aucune requête écriture Google. Ne pas utiliser cet outil pour d'autres packages.

## Ce qui est implémenté
- Interprétation stricte des réponses officielles `purchases.productsv2.getproductpurchasev2` : produit et option exacts, état acheté, non consommé, quantité 1 non remboursée, distinction achat/acquittement/en attente/annulation, offres location/précommande rejetées ; champs absents/ambigus ne donnent pas droit d'accès. Achat test et production séparés.
- Client GET Google prévu pour identifiants ADC autorisés et scope Android Publisher, package fixé, pas de redirection, réponse bornée et timeout. Le jeton d'achat est opaque ; pas de logs du jeton, URL ou corps d'erreur, pas de clé dans Git, pas de requête de production pendant ces tests.
- Registre SQLite privé idempotent par HMAC du jeton (clé indépendante hors Git) ; seules observations de statuts explicites, réponse ancienne ou erreur de transport ignorée, révocation/observation récente conservée. Aucun reçu, numéro de commande ou jeton brut stocké, aucun droit d'accès attribué.
- Tests de contrat sur données fictives et vraie base SQLite temporaire. Pas d'appel Google, pas de test transaction.

## Conditions avant activation
1. Produit et option réellement créés dans la bonne console, clé publique Billing vérifiée, clé de signature d'upload séparée, piste interne et compte test licencié.
2. Environnement Sync3D isolé autorisé, identifiants Google Cloud / Google Play Developer API avec droits du seul package, approvisionnement sécurisé sans exposer de secret. Ne pas réutiliser Parloya/MCP ni un compte ou une base d'une autre app.
3. Définir liaison au titulaire légitime : l'architecture actuelle ne comporte pas de compte Sync3D. Une simple connaissance d'un jeton ou un HMAC serveur ne prouve pas l'identité ni la possession légitime. Conserver la vérification locale de reçu et inventaire Play ; prévoir un contrat d'authentification/proof-of-entitlement, anti-rejeu et restauration sur appareils du titulaire, puis vérifier sur piste. Ne jamais donner access à partir du seul résultat de ce module.
4. Mettre en place endpoint HTTPS, règles anti-abus, rétention/purge et confidentialité, preuve signée du serveur si cache hors ligne utilisé, RTDN/notifications et rapprochement des remboursements si applicable. Tester disponibilité et absence de fuite de données. Le certificat/clé du service et la clé upload sont indépendants.
5. Le candidat ne déclenche volontairement **aucun acquittement ni remboursement**. Après validation du titulaire et achat test réel, concevoir acquittement fiable et idempotent en respectant les délais Play, gestion des erreurs et des révocations. Ne jamais simuler un achat ni utiliser une carte réelle pour un test non autorisé.
6. Data Safety et politique à actualiser sur les flux réellement activés (transmission du jeton, données de transaction, registre, droits, durée, prestataire et transferts). Aucun formulaire coché sur la base de ce code non déployé.

Références Google consultées le 15/12/2026 :
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2
- https://developer.android.com/google/play/billing/security
- https://developer.android.com/google/play/billing/lifecycle/one-time
