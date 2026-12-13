# Sync3D — Politique de confidentialité (PROJET À VALIDER, non publiée)
Date de préparation : 13 décembre 2026.
Périmètre : com.sync30.sync3d, édition Google Play uniquement. Ce document ne couvre pas l'APK personnelle.

## Responsable
Sync 30 Numérique, entreprise individuelle. Contact professionnel : skypieachannel@gmail.com. Site : https://sync30.onrender.com/numerique/.
Adresse de la politique publique prévue : https://sync30.onrender.com/numerique/sync3d/confidentialite.html (non publiée à ce jour).

## Traitements identifiés dans le code
- Photos choisies, textures, modèles GLB et animations : calcul et sauvegarde sur l'appareil, pour fournir les fonctions de création. Le logiciel n'effectue pas de reconnaissance d'identité ; la reconstruction faciale vise la géométrie. Le contenu peut néanmoins représenter des personnes identifiables. Utiliser uniquement des images que l'on est autorisé à traiter.
- Catalogue : les modèles tiers peuvent être téléchargés depuis leurs hébergeurs ; ces requêtes exposent normalement l'adresse IP et les informations réseau nécessaires au téléchargement.
- Licence : Google Play traite l'achat. L'app reçoit identifiants de produit, état d'achat, reçu signé et jeton ; elle vérifie et acquitte la transaction. L'app ne saisit pas le numéro de carte bancaire. La licence en cache permet l'utilisation hors ligne. Le futur contrôle serveur des révocations n'est pas encore implémenté.
- Essai : durée de découverte de 24 h à compter du premier lancement, compteur local. Ne pas promettre un essai unique par compte tant qu'il n'est pas effectivement lié à un compte.
- Sync Lien (facultatif) : serveur direct sur l'appareil, accès privé protégé par secret, connexion distante HTTPS si configurée. L'utilisateur choisit d'autoriser un client MCP, lequel peut envoyer des images et recevoir les résultats ; ne pas partager le lien privé avec des tiers non autorisés. Le relais personnel est désactivé dans l'édition publique. La configuration HTTPS et l'ouverture de ports peuvent rendre le téléphone joignable sur Internet. Des informations techniques peuvent être échangées avec les services de certificats et de réseau. Le fournisseur MCP choisi applique ses propres règles.
- Diagnostics : journal local, copie volontaire. Aucun envoi automatique de journaux à l'éditeur n'est revendiqué par ce code. Exclusion des journaux, secrets MCP et reçus de la sauvegarde Android ; les autres données peuvent être sauvegardées selon les réglages Android.
- Export : l'utilisateur décide de partager ses fichiers avec une autre application ou une destination de stockage ; le destinataire traite ces fichiers suivant ses propres règles.
- Aucune régie publicitaire ou télémétrie publicitaire identifiée dans les dépendances auditées ; à revérifier sur le bundle final et les SDK réellement intégrés.

## Conservation et contrôle
Les créations locales sont conservées jusqu'à leur suppression par l'utilisateur ou effacement des données de l'application. L'expiration de l'essai ne supprime pas les créations. Les fichiers exportés restent sous contrôle de l'utilisateur. Les entrées MCP peuvent demeurer sur l'appareil ; vérifier le parcours de suppression et de révocation des accès. Les durées de conservation chez les fournisseurs externes doivent être vérifiées selon leurs politiques.
Le responsable peut être contacté pour l'exercice des droits d'accès, rectification, effacement, limitation, opposition et portabilité selon les conditions légales. En France, réclamation possible auprès de la CNIL (https://www.cnil.fr/). Ne pas prétendre supprimer depuis le serveur des fichiers conservés seulement sur le téléphone.

## Bases et destinataires à confirmer dans la version définitive
Exécution du service demandé (création/export/licence), consentement lorsque requis (fonction facultative, signalement), intérêt légitime proportionné (sécurité, prévention des abus) et obligations légales. Vérifier les transferts internationaux et garanties de chaque destinataire.
Destinataires potentiels selon usage : Google Play, hébergeurs des modèles de catalogue, client MCP et autorité de certificats choisis, service d'assistance. Aucun nouveau destinataire de contrôle serveur/signalement ne doit être ajouté sans mettre à jour ce document.

## Verrous avant publication
Confirmer les flux réels sur l'APK final ; définir durées de conservation du futur serveur de signalement et de licence, compléter les droits et coordonnées, vérifier les obligations relatives aux contenus générés, tester suppression/révocation et accès examinateur. Publier sur l'URL professionnelle accessible sans connexion, puis ajouter son lien dans l'application. Déclarer Data Safety à partir du fonctionnement final, sans inventer des traitements ou cocher « aucune collecte » par défaut. Ne pas utiliser ce projet comme attestation définitive.
