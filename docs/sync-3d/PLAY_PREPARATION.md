# Sync3D — Google Play (préparation, non publiable)
Date : 13 décembre 2026. Éditeur : Sync 30 Numérique.
Base : main 959ec0f11f53074fd28324af84bcded69e6ff110 (6.19.0 / 83).
Branche de travail : work/sync3d-play. Ne pas fusionner dans main : l'APK personnelle com.chasmet.modeliseur3d et sa signature V6 doivent rester intactes.

## Décisions commerciales
- Nom public : Sync3D. Package candidat : com.sync30.sync3d (à vérifier dans la Console avant première publication).
- Téléchargement gratuit. Découverte complète de 24 h à compter du premier lancement, temps calendaire, sans carte, sans conversion automatique.
- Après expiration, achat volontaire unique non consommable : sync3d_lifetime, option lifetime, prix France 15,99 EUR TTC. Aucun abonnement.
- Les mises à jour de la licence sont comprises. Prix affiché issu de Play ProductDetails, localisé selon le pays. Restauration avec le même compte Play.
- Ne pas supprimer les créations à l'expiration. Prévoir un parcours de récupération/export des fichiers déjà créés, sans nouvelle génération.
- Moteurs locaux : conserver le fonctionnement hors connexion après installation des ressources. Aucun service cloud payant illimité n'est promis.

## Etat de cette intervention
FAIT : branche séparée, applicationId candidat, compile/target API 36, min 24, dépendance Billing 8.3.0 et ONNX 1.22.0 ; permission REQUEST_INSTALL_PACKAGES retirée et entrée de mise à jour GitHub retirée de l'accueil/réglages. Ce sont des modifications source, pas des tests ni un AAB. Nom launcher Sync3D.
BLOQUÉ : CHK Local 3 erreur interne ; CHK Agent Browser indique navigateur hors ligne ; Local 2 erreur interne. Play Console non consultée ; disponibilité du package, fiche et produits non vérifiés.
BLOQUÉ VOLONTAIREMENT : assembleRelease / bundleRelease jusqu'à paiement, signature et conformité vérifiés. Ne pas lever le verrou pour produire un faux candidat.

## Suite technique obligatoire
1. Implémenter découverte 24 h avec persistance, protection contre recul de l'horloge, définition explicite du comportement réinstallation. Évaluer stockage serveur existant si besoin d'une limite par compte ; pas de serveur dédié sans nécessité.
2. Billing : produit INAPP non consommable, prix Play, état PURCHASED vérifié, signature/reçu et acquittement avant droit ; PENDING, annulation et erreur transitoire sans faux droit ni retrait abusif. Restauration et contrôle des remboursements/révocations ; aucun consumeAsync. Ne jamais embarquer de compte de service/clé privée. Tester sur piste interne avec testeurs de licence.
3. Auditer tous les appels UpdateManager et la permission d'installation finale ; retirer les restes du canal APK public. Examiner Sync Lien/MCP : authentification, exposition des images/GLB, contrôle utilisateur, service spécial/boot, et aucun contournement de la licence. Ne pas publier de fonctionnalité non sécurisée.
4. Auditer les droits de redistribution commerciale des poids ONNX et des 259 assets, les licences et attributions (TripoSR, IS-Net, Depth Anything V2, Face Mesh, three.js, catalogue). Les mentions Sync Crédits restent visibles.
5. Mesurer la taille compressée du bundle avec bundletool (APK 6.18.1 : 508334612 octets ; plafond module de base Play : 500 Mo compressés selon documentation actuelle). Si nécessaire packs install-time Play Asset Delivery, chemin et empreintes des modèles adaptés ; pas de téléchargement de code natif externe.
6. CI séparée : SDK 36, tests unitaires et intégration, lint, test des modèles et animations, alignement ELF/ZIP 16 Ko sur arm64, essai Android 16, signature upload propre au package. Noms proposés des secrets : SYNC3D_KEYSTORE_BASE64, SYNC3D_KEYSTORE_PASSWORD, SYNC3D_KEY_ALIAS, SYNC3D_KEY_PASSWORD, SYNC3D_BILLING_PUBLIC_KEY. Aucune valeur dans le dépôt. Contrôler Play App Signing, versionCode et artefact.
7. Console : vérifier compte organisation, absence de fiche/package existant, créer la fiche une seule fois, type application/catégorie Art et design, gratuit + achats intégrés ; confidentialité spécifique, accès examinateur réel, IARC, données, permissions, captures réelles, icône et visuel, prix par pays. Importer AAB signé en interne, relire et tester achat/expiration/restauration/révocation. Soumettre en production uniquement si vérifié.

## Proposition de fiche française (à valider après tests)
Nom : Sync3D : Modélisation 3D
Description courte : Créez, animez et exportez vos modèles 3D GLB à partir de vos photos.
Description longue : Transformez vos photos en modèles 3D, explorez les outils Sync Atelier, Sync Photo et Sync Fusion, puis donnez vie à vos créations avec Sync Motion. Importez, visualisez et exportez vos fichiers GLB. Les reconstructions à partir d'une photo estiment les surfaces invisibles ; le résultat dépend des images et de la puissance de votre appareil. Découvrez Sync3D gratuitement pendant 24 heures. Débloquez ensuite l'accès à vie par un paiement unique de 15,99 € en France, mises à jour incluses, sans abonnement ni prélèvement automatique. Prix local affiché dans Google Play.
