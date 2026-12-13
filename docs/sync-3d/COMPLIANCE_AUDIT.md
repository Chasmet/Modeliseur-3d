# Sync3D — Audit de conformité et reprise — 13 décembre 2026
Éditeur Sync 30 Numérique. Dépôt Chasmet/Modeliseur-3d ; branche work/sync3d-play, ne jamais fusionner avec main.
Public com.sync30.sync3d, v6.19.0 code 83, SDK 36/min24. Personnel com.chasmet.modeliseur3d préservé.
Console organisation : formulaire création ouvert, nom Sync3D : Modélisation 3D, package disponible, langue fr-FR, Application, Free, protection automatique activée. Deux déclarations non cochées ; application pas créée ni soumise. Essai 24h, achat non consommable sync3d_lifetime / lifetime, 15,99 EUR France, pas d'abonnement ; 5 langues FR EN ES AR PT et régions éligibles.

## FAIT / TESTÉ
- CI 49149755796 : sources et tests studio, traduction initiale.
- Correction du reste d'actualisation GitHub dans HomeActivity ; permission install packages retirée précédemment. Retrait demande exemption batterie, cleartext interdit dans manifeste, retrait chemin APK de FileProvider.
- Risque identifié sur le relais historique : route MCP sans authentification sélectionnant le dernier appareil actif. Public isolé de ce relais : mode direct obligatoire, fallback bloqué, information utilisateur, données MCP/diagnostic et reçus exclus de sauvegarde. Aucun changement de main ni du serveur personnel. Nécessite tests Android et contrôle de la sécurité du mode direct.
- CI 49151033582 : contrôle sources terminé avec succès après ces corrections. Aucun achat réel ni test téléphone.
- Politique de confidentialité : projet documenté dans docs/sync-3d/PRIVACY_DRAFT.md, pas encore publié. Mentions de composants corrigées.
- Workflow complet d'audit debug créé (commit 9ca5a33e136fd10cfdbcbc0e8f9be7df5eb38467), run 49151421246 réussi sur l'ancien commit 9ca5a33. AAB debug : 481991330 octets ; APK debug : 520090048 octets ; téléchargement Bundletool : 481661754–481716634 octets ; PAGE_ALIGNMENT_16K et contrôle ELF/ZIP réussis. Aucun AAB release signé. Ces mesures concernent l'ancien candidat.

## BLOQUÉ / RESTANT
- TripoSR MIT, Depth Anything V2 Small et IS-Net officiel Apache 2.0 : usage commercial sous conditions d'attribution. Face Mesh : provenance/licence de la version 468 exacte à documenter définitivement. Catalogue : licences des 12 GLB externes relues dans Khronos, CC0 ou CC BY 4.0 ; provenance des 247 modèles générés à documenter ; vérifier les 12 fichiers réellement téléchargés avec leurs nouvelles métadonnées et les exports sur appareil.
- Conditions Google Play contenu IA : valider champ d'application, prévention des contenus interdits et signalement intégré sans quitter l'application si applicable. Pas de backend de signalement déployé. Projet Supabase existant identifié ; ne pas créer de serveur dédié ni toucher aux données d'autres applications. Concevoir stockage isolé et RLS, accès minimal et contrôles anti-abus, durée de conservation.
- Confidentialité : publier la politique finalisée sur site professionnel et dans l'app ; Data Safety exacte, suppression des données et révocation accès MCP. Contrôler permission service foreground et comportement Android 16. Traductions restantes et captures réelles.
- Paiements : clé publique Billing, produit, prix, vérification serveur des achats/révocations, restauration et test réel sur Play interne ; essai local réinitialisable après effacement des données.
- Export américain : inventorier les fonctions cryptographiques (TLS/HTTPS, stockage des secrets/Android Keystore, PKCS12), déterminer les obligations exactes avec l'éditeur ; aucune attestation automatique.
- Clé publique de distribution et clé upload non créées. Aucun AAB release signé. Le verrou de compilation release demeure. Ne pas utiliser une signature de debug ou personnelle pour la fiche publique.

## Références officielles
https://github.com/VAST-AI-Research/TripoSR
https://github.com/DepthAnything/Depth-Anything-V2
https://huggingface.co/skytnt/anime-seg
https://huggingface.co/onnx-community/anime-seg-ONNX/tree/25f233dc9f60e116dc79a5ba7e9575585388a36f
https://developer.android.com/guide/practices/page-sizes
https://support.google.com/googleplay/android-developer/
https://www.bis.gov/

## Avancement complémentaire du 13 décembre 2026
- IS-Net : comparaison CI 49152847219 réussie. Ancienne conversion 176068431 octets ; fichier auteur 176069933 octets. Entrée img [1,3,1024,1024], sortie mask [1,1,1024,1024], float32 identiques. Deux images synthétiques, MAE et erreur maximale 0.0. Modèle public remplacé par le fichier officiel a0a563c41338cbe0d23dfb4bfc3e243c518e5768, SHA-256 f15622d853e8260172812b657053460e20806f04b9e05147d49af7bed31a6e99. Licence Apache 2.0 embarquée ; cache versionné ; contrôles hash APK et diagnostic actualisés. Aucune équivalence générale ni qualité Android réelle revendiquée.
- Catalogue : les 12 modèles Khronos sont fixés au commit e124e8d8d7330a5372bc2b4d00d39a4a9d7997ea, crédits corrigés d'après leurs README Legal, CC BY ou CC0. Les GLB téléchargés reçoivent attribution et liens dans asset.copyright/asset.extras, chunk binaire inchangé ; cache versionné préservant les anciennes copies. Test synthétique GlbAttributionTest, compte de 259 (247 locaux) et préflight 49152739514 réussis. Tests de téléchargement/export des 12 vrais fichiers restent nécessaires.
- Signature : Gradle attend SYNC3D_KEYSTORE_PATH, SYNC3D_KEYSTORE_PASSWORD, SYNC3D_KEY_ALIAS, SYNC3D_KEY_PASSWORD. La tâche verifySync3DUploadCertificate vérifie la clé et le certificat sans exposer la clé privée, refuse alias debug et empreinte personnelle connue. Préflight 49152784950 réussi (ne teste pas de clé réelle). Aucun secret ni JKS créé/configuré ; verrou release maintenu. La CI d'audit 49152784980 a été annulée par concurrence, pas par échec de compilation.
- Sécurité MCP : la version publique accepte des octets image base64, pas de requêtes URL contrôlées à distance, pour éviter l'accès réseau indésirable. Contrôle de licence à l'entrée de la commande de génération. Cette restriction touche seulement Sync3D public ; tests Android encore requis. Le serveur historique et main ne sont pas modifiés.
- Dernier code audité à reconstruire : 3a828f2f86441d49f374951a214d2b1c3dfceae2 ; CI sources 49153035284 en cours et audit complet debug 49153035304 en file d'attente au dernier contrôle. Pas de release ni de déclaration réglementaire effectuée.
- Références supplémentaires : https://huggingface.co/skytnt/anime-seg ; https://github.com/KhronosGroup/glTF-Sample-Assets/tree/e124e8d8d7330a5372bc2b4d00d39a4a9d7997ea/Models ; https://support.google.com/googleplay/android-developer/answer/13985936 ; https://support.google.com/googleplay/android-developer/answer/113770?hl=fr . La politique Google exige prévention des contenus interdits et signalement intégré pour applications couvertes par sa politique IA. Par prudence traiter Sync3D comme couvert tant qu'une exemption n'est pas confirmée. L'export crypto ne peut pas être certifié sur la seule présence de HTTPS.
