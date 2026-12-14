# Sync3D — Préremplissage des formulaires Google Play
13 décembre 2026 — brouillon de travail, non soumis. Les questions exactes sont à relire dans la Console ; fiche créée et accessible le 14 décembre 2026. Ne pas transformer une proposition en déclaration définitive sans contrôle.

## 1. Identité et fiche
Nom : Sync3D : Modélisation 3D
Package : com.sync30.sync3d
Éditeur : Sync 30 Numérique
Catégorie proposée : Art et design
Type : application (pas jeu, terrain de simulation accessoire).
Langue principale : fr-FR. Localisations : en-US, es-ES, ar, pt-BR. Textes : PLAY_LISTINGS_5_LANGUAGES.json.
Site : https://sync30.onrender.com/numerique/
Assistance : skypieachannel@gmail.com
Confidentialité : https://sync30.onrender.com/numerique/sync3d/confidentialite.html (HTTP 200 vérifié précédemment).
Prix du téléchargement : gratuit. Achat unique à vie non consommable : sync3d_lifetime, option lifetime, prix France 15,99 EUR ; pas d'abonnement ; essai local 24 h sans reconduction automatique. Prix internationaux localisés par Google Play. Distribution : pays éligibles, filtrer restrictions légales avant sélection.

## 2. Contenu de l'application
- Publicité : Non, selon les dépendances auditées. Revalider sur AAB final.
- Accès : fonctionnalités soumises à essai/achat. Déclarer accès restreint. Prévoir accès examinateur gratuit, réutilisable, sans compte Sync3D, sans paiement, avec code provisionné en privé. Ne jamais coller le hash ou le code fictif dans Console. Instructions provisoires en anglais : "Open Sync3D, open Settings and the license screen, choose Reviewer access, enter the provided access code, unlock, and enter the app. No purchase or network connection is required for review access. Re-enter the code after restarting." Relire libellés et vérifier parcours réel avant envoi.
- Comptes : aucun compte Sync3D. Pas de connexion utilisateur au serveur de l'éditeur. Google Play utilise son propre compte pour acheter/restaurer. Pas de demande de suppression de compte Sync3D à prévoir ; suppression des fichiers locaux via paramètres Android, export avant effacement.
- Audience cible proposée : 18 ans et plus au lancement, outil créatif avancé, sans ciblage enfants. C'est une proposition de ciblage, pas une classification IARC ; décision à valider selon public réellement visé. Ne pas déclarer conçu pour enfants par défaut.
- IARC : questionnaire à compléter selon contenu réellement accessible. Déclarer achats intégrés ; catalogue de modèles d'armes et animations de combat dans environnement d'essai à signaler si les questions portent dessus ; pas de réseau social ou chat entre utilisateurs ; pas de loterie ou jeu d'argent identifié. Vérifier les représentations effectives de violence, sang, nudité et contenus générés. Ne pas garantir PEGI 3 ni un âge IARC avant résultat officiel.
- Permissions : WAKE_LOCK pour calcul local, permission Billing éventuelle injectée par SDK ; pas d'Internet, MCP, accès réseau ou service spécial de connexion dans l'APK audité. Vérifier le manifeste fusionné final.
- Santé, finance, actualités, gouvernement : hors objet fonctionnel ; vérifier les questions exactes et répondre non aux déclarations sectorielles si aucun changement de périmètre.

## 3. Sécurité des données — grille préparatoire
Google définit la collecte comme un transfert hors appareil, y compris via SDK. Le simple traitement sur appareil ne constitue pas une collecte à déclarer.
| Type | Traitement observé | Réponse proposée |
|---|---|---|
| Photos et images importées | Sélecteur Android, traitement local, reconstruction visage/volume | Pas de collecte par l'atelier dans l'APK audité ; vérifier flux finaux |
| Fichiers et documents GLB | Stockage local, export volontaire vers destination choisie | Pas de collecte par l'atelier ; examiner les exceptions de partage à l'initiative de l'utilisateur |
| Historique des achats | Google Play Billing, reçu signé et cache local | Vérifier le traitement par Billing et Google Play, ne pas cocher aucune collecte globale sans justification |
| Identifiants, diagnostics, usage | Journal local et dépendances ; pas de serveur éditeur ni télémétrie identifiée | Pas de collecte propre identifiée ; vérifier SDK final |
| Coordonnées, localisation, contacts, messages | Aucune fonction nécessitant ces données identifiée | Non sous réserve d'audit final |
| Signalement IA | Non implémenté à ce jour | Réviser déclaration et confidentialité si un flux de signalement est ajouté |

Sécurité en transit : ne pas répondre "toutes données chiffrées" simplement parce que le logiciel est hors ligne ; déterminer si question applicable aux flux effectivement déclarés. La politique de confidentialité doit décrire les achats, les sauvegardes Android, les exports choisis et assistance.
Pas de collecte ou partage déclaré définitivement avant analyse finale de chaque SDK et du fonctionnement de la version signée.

## 4. Visuels et mise en production
Icône 512 x 512 et bannière 1024 x 500 à vérifier ; captures d'écran réelles, idéalement accueil, import photo, GLB reconstruit, animation, catalogue, export. Ne pas inventer une capture de l'application ou des capacités non testées. La signature publique, le produit d'achat, les pays et les transactions internes restent non configurés. Ne pas lever le verrou release.

## 5. État de la demande d'assistance
Ticket Google Play policies envoyé, statut Pending confirmé dans Console. Réponse non reçue lors du contrôle Gmail. Ticket facultatif : pas une procédure obligatoire pour toutes les applications. Il clarifie le champ spécifique de la politique IA, sans attester l'export.
Le 14 décembre 2026, la fiche a été créée : https://play.google.com/console/u/0/developers/6943961586606925576/app/4974135336550533686/app-dashboard . Tableau de bord relu via CHK Browser Local 3 : 0/12 formalités initiales complétées ; les rubriques initiales sont visibles, production et pistes élargies encore verrouillées. Aucun formulaire n'a été enregistré ou AAB importé lors de cette vérification. La réponse Google a été rapportée : pas de prévalidation, soumission possible, exigences de prévention du contenu interdit et de signalement IA intégré, examen pouvant prendre sept jours ; elle n'est pas une approbation.
Préflight sources 49159274316 réussi. Simulation Android 49159274383 en échec avant tests : journal du job 151224071010 relu le 14 décembre, nombreuses réponses Maven Central HTTP 429 Too Many Requests lors des résolutions, y compris via le portail plugins. Cela ne démontre pas une incompatibilité Kotlin. Relance des jobs en échec acceptée par GitHub le 14 décembre, résultat à contrôler (liste des jobs encore vide immédiatement après relance) : https://github.com/Chasmet/Modeliseur-3d/actions/runs/49159274383 . Aucun test réel ni validation de navigation revendiqué. Ne pas relancer à nouveau si cette tentative est en cours ; comparer le SHA testé au candidat final.

## 6. Reprise opérationnelle nocturne
- Continuer uniquement sur `work/sync3d-play`, candidat 6.19.0 (83), avec l'essai 24 h et l'achat à vie 15,99 € France, `sync3d_lifetime` / `lifetime`. La version personnelle 6.22.0 (86), package distinct, ne doit pas être fusionnée ou modifiée.
- Priorité : implémenter et vérifier un signalement depuis l'application, avec réception effective par le développeur et traitement/modération. Le simple lien externe ou bouton factice ne suffit pas. Prévenir les contenus interdits et réviser confidentialité/Data safety en fonction du flux réel ; ne pas supposer que le calcul local est exempté. Voir https://support.google.com/googleplay/android-developer/answer/13985936 .
- Visuels : utiliser les captures réelles de la variante publique ; vérifier l'étiquetage applicable aux assets IA lors de leur import sur Play Console : https://support.google.com/googleplay/android-developer/answer/17262077 .
- La branche publique est relue ; le verrou `bundleRelease`/`assembleRelease` est toujours actif. Ne pas lever sans traiter les préconditions. Aucune signature de production, transaction réelle ou soumission n'est prouvée.
- Les formulaires accessibles sont : confidentialité, accès, publicité, classification, audience, sécurité des données, administration publique, finance, santé, statut de commerçant, catégorie/contact, fiche commerciale. Compléter uniquement les réponses vérifiables. L'interface a été ouverte mais la navigation vers la confidentialité n'a pas encore été confirmée (clic CHK non confirmé, page relue inchangée). Ne pas créer de nouvelle fiche.
- Relances planifiées jusqu'au 15 décembre à 06h00, heure de Paris. Relire le statut réel et éviter doublons ; documenter chaque action et ses preuves dans ce dossier. Si Google affiche un examen en cours, ne pas resoumettre.

## 7. Sources Google officielles
https://support.google.com/googleplay/android-developer/answer/9859152
https://support.google.com/googleplay/android-developer/answer/9859455
https://support.google.com/googleplay/android-developer/answer/10787469
https://support.google.com/googleplay/android-developer/answer/9867159
https://support.google.com/googleplay/android-developer/answer/9859655
https://support.google.com/googleplay/android-developer/answer/14094294
https://support.google.com/googleplay/android-developer/answer/13985936
https://developer.android.com/google/play/billing/integrate
