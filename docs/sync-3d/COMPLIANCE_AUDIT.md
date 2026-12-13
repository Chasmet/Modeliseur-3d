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
- Workflow complet d'audit debug créé (commit 9ca5a33e136fd10cfdbcbc0e8f9be7df5eb38467), run 49151421246 en cours lors du contrôle. Il ne soumet pas d'AAB et n'utilise aucune signature de production ; contrôle poids, bundletool, taille et ELF/ZIP 16K. Ne pas considérer la taille ou le contrôle 16K comme validés avant résultats.

## BLOQUÉ / RESTANT
- TripoSR upstream MIT et Depth Anything V2 Small Apache 2.0 : licence commerciale sous conditions d'attribution vérifiée. IS-Net original SkyTNT Apache 2.0 ; droits/provenance de la conversion ONNX exacte onnx-community/anime-seg-ONNX rev 25f233dc9f60e116dc79a5ba7e9575585388a36f restent à confirmer. Face Mesh : vérifier licence des poids exacts. Catalogue : audit individuel des 12 GLB Khronos, licences/attributions et révision fixe, puis droits des 247 autres assets. Aucun retrait silencieux ni remplacement de poids non testé.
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
