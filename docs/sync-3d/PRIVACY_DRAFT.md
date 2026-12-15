# Sync3D — Politique de confidentialité (PROJET À VALIDER, non publiée)
Date de préparation : 13 décembre 2026.
Périmètre : com.sync30.sync3d, édition Google Play uniquement. Ce document ne couvre pas l'APK personnelle.

## Responsable
Sync 30 Numérique, entreprise individuelle. Contact professionnel : skypieachannel@gmail.com. Site : https://sync30.onrender.com/numerique/.
Adresse de la politique publique prévue : https://sync30.onrender.com/numerique/sync3d/confidentialite.html (non publiée à ce jour).

## Traitements identifiés dans le code
- Photos choisies, textures, modèles GLB et animations : calcul et sauvegarde sur l'appareil, pour fournir les fonctions de création. Le logiciel n'effectue pas de reconnaissance d'identité ; la reconstruction faciale vise la géométrie. Le contenu peut néanmoins représenter des personnes identifiables. Utiliser uniquement des images que l'on est autorisé à traiter.
- Catalogue : 247 modèles générés localement et 12 modèles tiers intégrés à la compilation. Aucun téléchargement de modèle à l'exécution. Les liens de provenance ouverts volontairement dans le navigateur relèvent des fournisseurs concernés.
- Licence : Google Play traite l'achat. L'app reçoit identifiants de produit, état d'achat, reçu signé et jeton ; elle vérifie et acquitte la transaction. L'app ne saisit pas le numéro de carte bancaire. La licence en cache permet l'utilisation hors ligne. Le futur contrôle serveur des révocations n'est pas encore implémenté.
- Essai : durée de découverte de 24 h à compter du premier lancement, compteur local. Ne pas promettre un essai unique par compte tant qu'il n'est pas effectivement lié à un compte.
- Aucun connecteur MCP, serveur réseau, liaison ChatGPT ni relais de calcul dans l'édition publique. Les composants de l'APK personnelle sont exclus du build Google Play. Le retrait de la permission Internet est vérifié sur l'APK produit avant publication.
- Diagnostics : journal local, copie volontaire. Aucun envoi automatique de journaux à l'éditeur n'est revendiqué par ce code. Exclusion des journaux et reçus de la sauvegarde Android ; les autres données peuvent être sauvegardées selon les réglages Android.
- Export : l'utilisateur décide de partager ses fichiers avec une autre application ou une destination de stockage ; le destinataire traite ces fichiers suivant ses propres règles.
- Aucune régie publicitaire ou télémétrie publicitaire identifiée dans les dépendances auditées ; à revérifier sur le bundle final et les SDK réellement intégrés.

## Conservation et contrôle
Les créations locales sont conservées jusqu'à leur suppression par l'utilisateur ou effacement des données de l'application. L'expiration de l'essai ne supprime pas les créations. Les fichiers exportés restent sous contrôle de l'utilisateur. Les durées de conservation chez les fournisseurs externes doivent être vérifiées selon leurs politiques.
Le responsable peut être contacté pour l'exercice des droits d'accès, rectification, effacement, limitation, opposition et portabilité selon les conditions légales. En France, réclamation possible auprès de la CNIL (https://www.cnil.fr/). Ne pas prétendre supprimer depuis le serveur des fichiers conservés seulement sur le téléphone.

## Bases et destinataires à confirmer dans la version définitive
Exécution du service demandé (création/export/licence), consentement lorsque requis (fonction facultative, signalement), intérêt légitime proportionné (sécurité, prévention des abus) et obligations légales. Vérifier les transferts internationaux et garanties de chaque destinataire.
Destinataires potentiels selon usage : Google Play, applications ou fournisseurs de documents choisis par l'utilisateur, navigateur lors de l'ouverture volontaire d'un lien, service d'assistance. Aucun nouveau destinataire de contrôle serveur/signalement ne doit être ajouté sans mettre à jour ce document.

## Verrous avant publication
Confirmer les flux réels sur l'APK final ; définir durées de conservation du futur serveur de signalement et de licence, compléter les droits et coordonnées, vérifier les obligations relatives aux contenus générés, tester suppression, restauration des achats et accès examinateur. Publier sur l'URL professionnelle accessible sans connexion, puis ajouter son lien dans l'application. Déclarer Data Safety à partir du fonctionnement final, sans inventer des traitements ou cocher « aucune collecte » par défaut. Ne pas utiliser ce projet comme attestation définitive.

## Modification demandée par l'éditeur le 13 décembre 2026
Sync3D Google Play est une édition locale, sans serveur MCP. Achat et restauration passent par le service Google Play. Le contenu importé via un fournisseur de documents, les exports, les sauvegardes Android ou les liens ouverts volontairement peuvent impliquer un service externe choisi par l'utilisateur. Le contrôle final de la licence, du parcours hors ligne et du mécanisme de signalement IA reste nécessaire. Ce document est un brouillon non publié.

## Mise à jour de la reprise du 15 décembre 2026 — dissocier l'état public et le projet
Le texte ci-dessus demeure un document de travail historique du 13 décembre. La politique de la variante actuellement hors ligne a été effectivement publiée à l'URL professionnelle ci-dessus (HTTP 200 déjà vérifié, relue via CHK Browser Local 3 lors de la nuit du 14 au 15). Ne pas la remplacer par les paragraphes ci-dessous avant activation constatée et audit final.

### Addendum signalement IA — projet conditionné au déploiement, non publié
Si le futur service de signalement est activé, chaque utilisateur pourra signaler depuis les écrans de l'application une catégorie de contenu et la fonction concernée. L'envoi volontaire comprendra un identifiant aléatoire du signalement, la catégorie, la fonction, la version de Sync3D et un commentaire facultatif (500 caractères au plus). Le code ne joint ni photo, GLB, fichier local, identité de compte, identifiant d'appareil ni jeton d'achat. Le texte libre peut néanmoins contenir des informations personnelles, malgré la consigne de ne pas en saisir.
Le mécanisme actuel prévoit un POST HTTPS vers un point de terminaison Sync3D dédié, réception persistante dans une boîte privée de modération, identifiant de reçu et possibilité de nouvelle tentative. Le récepteur utilise le pair IP de la connexion pour un quota anti-abus, avec HMAC à clé serveur et compartiment quotidien ; un proxy TLS éventuel peut traiter l'adresse IP et des métadonnées réseau. Ceci est un dispositif de pseudonymisation, non une garantie d'anonymat. L'architecture sera à adapter à la topologie réellement retenue.
Finalités à formaliser : examen du signalement, prévention des abus et amélioration des protections, sécurité opérationnelle. Le destinataire réel, l'hébergeur et le lieu de stockage devront être indiqués après choix et preuve. Aucune retransmission commerciale annoncée. Base légale et modalités d'exercice des droits à vérifier en fonction de l'exploitation réelle ; l'utilisateur doit pouvoir citer la référence reçue pour une demande.
La boîte SQLite candidate conserve les rapports en attente et permet une suppression des rapports déjà traités par commande administrative. Aucun délai fixe ni tâche de purge automatique n'est encore configuré. Le mécanisme de quota supprime les anciennes entrées en cours de traitement, pas selon une tâche indépendante. Ne promettre aucune durée de conservation avant mise en place et vérification ; définir un délai pour les rapports traités, un délai de traitement des rapports en attente, une règle sur les sauvegardes et une purge régulière des métadonnées de quota.
Le test CI du 15 décembre a validé TLS local, rejet du certificat non approuvé, réception confirmée, idempotence et ligne SQLite unique. Il ne valide ni un hébergement de production ni ses journaux, accès modérateurs, politique de sauvegarde ou transferts internationaux. L'application publique reste sans permission INTERNET, avec l'interface de signalement inactive. La politique réellement publiée ne doit décrire que les flux de la version effectivement distribuée.
