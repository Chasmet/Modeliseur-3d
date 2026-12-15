# Sync3D — Registre de signature et de reprise
Date : 13 décembre 2026
Éditeur : Sync 30 Numérique
Dépôt : https://github.com/Chasmet/Modeliseur-3d
Branche publique de préparation : work/sync3d-play
Package public construit : com.sync30.sync3d ; fiche Play dédiée existante (IDs ci-dessous), écran détail package à relire lorsque CHK sera au premier plan.
Package personnel à préserver : com.chasmet.modeliseur3d
Base 6.19.0 / versionCode 83 ; compileSdk/targetSdk 36 ; minSdk 24.
Offre : 24 heures de découverte gratuite, puis achat unique à vie 15,99 EUR en France, mises à jour comprises, sans abonnement.
Produit proposé : sync3d_lifetime ; option d'achat : lifetime.
Dossier CHK demandé : Documents/application/modeliseur 3d/signature application et autre/

## Etat des signatures
- Aucune nouvelle clé d'importation ou clé de distribution Sync3D créée ni confirmée.
- Alias proposé : sync3d-upload (à confirmer lors de la création sécurisée).
- Certificat upload SHA-256/SHA-1 : à renseigner après export réel.
- Certificat Play App Signing SHA-256/SHA-1 : à renseigner après inscription et lecture de la Console.
- Le certificat historique de la version personnelle n'est pas le certificat public à utiliser par défaut.
- Le rapport APK personnel 6.18.1 donne SHA-256 certificat 29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335 ; ce repère n'est pas une nouvelle vérification de signature.
- Aucun mot de passe, JKS privé, jeton ou code d'accès dans ce registre ou dans le dépôt public.

## Procédure de signature publique
1. Vérifier la disponibilité du package et l'absence de fiche ou d'une clé préexistante dans le compte Play organisation. Ne pas régénérer une clé déjà utilisée.
2. Choisir Play App Signing, isoler la clé d'importation de Sync3D, générer et sauvegarder le JKS uniquement dans un coffre sécurisé. Exporter le certificat public.
3. Configurer les secrets de compilation dans un environnement release protégé (noms proposés : SYNC3D_KEYSTORE_BASE64, SYNC3D_KEYSTORE_PASSWORD, SYNC3D_KEY_ALIAS, SYNC3D_KEY_PASSWORD, SYNC3D_BILLING_PUBLIC_KEY). La clé Billing publique n'est pas un certificat d'importation.
4. Signer le bundle release ; contrôler jarsigner -verify, keytool -printcert -jarfile, sha256sum et bundletool dump manifest. Vérifier alignement natif 16 Ko, taille, package, version, non-debuggable et absence d'installateur externe.
5. Sauvegarder dans le dossier CHK les certificats publics, leurs empreintes, le registre à jour et les preuves de test. Conserver les clés privées chiffrées et séparées des documents publics.
6. Importer l'AAB en test interne, configurer et activer le produit non consommable, prix France 15,99 EUR et disponibilité réelle ; tester transactions de licence, restauration, révocation, expiration et mises à jour sans repayer.

## Avancement vérifié
- Code PlayLicense, LicenseActivity, PlayApplication, TrialClock et TrialStore présents dans la branche publique. Manifeste relié au contrôle de licence, bouton restauration dans réglages. Cache de reçu exclu des sauvegardes. L'édition publique exclut le MCP ; la mention historique d'accès MCP ne concerne pas ce binaire.
- La vérification locale de la logique TrialClock, sur une copie de la classe Java, a réussi 9 assertions. Aucun test Android ni achat réel revendiqué.
- GitHub Actions : premiers runs 49144936326 et 49144989216 en échec avant compilation (sdkmanager absent). Workflow corrigé, Ubuntu 24.04 et chemin SDK explicite ; runs 49145097151 et 49145145733 terminés avec succès. Job 151178958227 : SDK 36, package isolé et compilation des sources / tests TrialClock réussis ; aucun bundle release ni test Android réel.
- Verrou de release maintenu. AAB signé non généré, Play Console inaccessible (Local 3 reconnecté, Android joignable, demande navigateur en attente d’approbation), produit non créé ni activé. Aucun transfert dans le dossier CHK confirmé.
- Limites : essai local réinitialisable après effacement des données ; vérification serveur des achats/révocations et test complet à finaliser ; accès aux créations après expiration non finalisé ; audit licences de modèles et sécurité MCP, confidentialité, taille et tests Android 16/16 Ko restant.

## Contrôle de reprise du 15 décembre à 04 h
Fiche Play existante (compte organisation 6943961586606925576, application 4974135336550533686), pas de soumission constatée sur tableau de bord. Package public construit com.sync30.sync3d. La release personnelle v6.22.0 / tag cible 00ce72acb87d6aa3ac29e099043edb19a0b5ce3f reste intacte, APK 508 970 915 octets. L'identité de la **clé d'importation** de cette fiche n'a pas été confirmée en Console; la session CHK n'est pas au premier plan. Demande GitHub de métadonnées des secrets non autorisée ; aucune valeur n'a été lue ni écrite. NE PAS créer une autre clé à l'aveugle et ne pas lever le verrou release.
Un vérificateur indépendant de signature de chaque entrée JAR/AAB est ajouté dans `tools/sync3d-signing` avec une recette de preuve cryptographique utilisant uniquement des clés éphémères de test. Il exige l'empreinte upload approuvée enregistrée indépendamment, rejette les fichiers non signés/modifiés/partiellement signés et le certificat historique personnel connu. Le test CI ne signe pas un AAB public ni n'inscrit une clé dans Google Play.

## Durcissement de la vérification d'identité à 05 h
Le task `:app:verifySync3DUploadCertificate` exige maintenant, en plus des quatre variables de coffre existantes (`SYNC3D_KEYSTORE_PATH`, `SYNC3D_KEYSTORE_PASSWORD`, `SYNC3D_KEY_ALIAS`, `SYNC3D_KEY_PASSWORD`), l'empreinte publique **indépendamment confirmée** `SYNC3D_UPLOAD_CERT_SHA256` (sans secret dans la ligne de commande ou le dépôt). Le vérificateur JDK refuse certificat personnel connu, sujet Android Debug / alias androiddebugkey, empreinte différente, certificat expiré/invalide et RSA <2048 ; preuve cryptographique de possession et de cohérence clé/certificat en mémoire sans écrire un fichier signé. La seule valeur affichée sur réussite est l'empreinte publique correspondante. Test de clés jetables prévu en CI ; aucun vrai certificat consulté/clé créée ni release. L'identité de la clé upload de cette fiche Play est toujours inconnue en raison de CHK en arrière-plan. Ne pas renseigner l'empreinte attendue à partir d'une clé auto-générée sans preuve indépendante de la Console. Le vérificateur indépendant de l'AAB signé reste requis en plus du contrôle de clé. Le verrou release ne change pas.

TESTÉ : préflight réel [49460968707](https://github.com/Chasmet/Modeliseur-3d/actions/runs/49460968707), 7 contrôles de keystore jetable (correspondance acceptée, mauvaise empreinte, empreinte absente, mauvais alias, mauvais mot de passe, certificat Android Debug, RSA faible refusés) et 6 contrôles JAR signés jetables. Aucune clé de l'éditeur et aucune transaction réelle. La vérification Gradle d'une clé d'upload réelle ne doit être effectuée que dans le coffre protégé après confirmation indépendante de Play. Aucun changement de registre personnel.
