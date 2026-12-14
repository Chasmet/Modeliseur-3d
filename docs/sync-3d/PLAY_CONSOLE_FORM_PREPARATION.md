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


## Journal de reprise — 14 décembre 2026, 23 h (Paris)
- FAIT / vérifié : les deux PDF de reprise ont été lus, fiche existante et compte correct sur CHK Browser Local 3 (tableau de bord, 0/12 formalités initiales, aucune preuve de soumission). L'onglet n'était pas au premier plan Android (`foreground=false`). Deux méthodes de navigation en lecture vers la confidentialité ont été tentées : sélecteur introuvable, puis geste accepté mais effet non confirmé, URL et révision inchangées. Aucun formulaire n'a été validé. Ne pas répéter des gestes sans état réel; reprendre en premier plan si possible.
- Git public initial : 601350f13b53a639d58ca687de21fc1d1b1d60aa, +3 commits par rapport au PDF, uniquement ce document modifié. Préflight réussi [49399893932](https://github.com/Chasmet/Modeliseur-3d/actions/runs/49399893932). La dernière Release personnelle vérifiée par API reste v6.22.0, APK 508 970 915 octets. Aucun changement personnel ou Parloya.
- TESTÉ : tentative 49159274383 job 152046407853 puis nouvelle tentative unique job 152062454960 : 83 tests Node réussis sur les logs, code Android compilé, MAIS le smoke Android n'a pas démarré ; même HTTP 429 sur nativeruntime-dist-compat:1.0.16. Aucun XML de résultats. N'effectuer plus de relance identique. Ce commit ajoute un autre endpoint Maven Central canonique, uniquement pour cette version du module et uniquement sous -Psync3dOfflineSmoke; déclenche un nouveau test, sans supprimer les assertions. Résultat de CI à vérifier (pas encore validé).
- FAIT / TESTÉ LOCALEMENT : première réception HTTP et boîte SQLite privée de signalement IA dans tools/sync3d-reporting, 5 tests unitaires/intégration loopback réussis deux fois, avec texte de test et fichiers temporaires. Pas de service public, pas de modification du manifeste ni de connexion Android ; le contrôle des abus, le déploiement durable sous TLS, l'accès opérateur, la prévention IA et l'interface restent à implémenter/valider. La règle officielle Google exige un signalement dans l'app et une exploitation des retours pour prévenir les contenus interdits (https://support.google.com/googleplay/android-developer/answer/13985936). Ne pas prétendre avoir reçu un rapport de production.
- BLOQUÉ : aucun hébergement de signalement propre à Sync3D trouvé dans les services et projets consultés; le site Sync30 est statique, les autres bases et services ne doivent pas être réutilisés pour une autre app sans isolation explicite. Le contact politique HTTP 200 antérieur est documenté; la vérification web directe a échoué ce soir. Le connecteur des notes téléphone a expiré, mettre à jour ce registre Git plutôt que prétendre avoir écrit sur le téléphone. Pas de code d'examinateur ni de clé upload confirmés.
- RESTANT : vérifier CI du nouveau commit, poursuivre interface et hébergement de signalement réels + prévention, audit des données et mise à jour politique, puis titres/captures de la variante publique, produit et clés, build signé et tests Google Play. Ne pas soumettre actuellement.


## Journal de reprise — 15 décembre 2026, 00 h (Paris)
- FAIT / vérifié : sur le bon compte/app (ID 4974135336550533686), CHK Browser Local 3 relit encore 0/12 formalités et `foreground=false`. Aucun AAB ni envoi à l'examen visible. Ne pas répéter les gestes bloqués : aucune formalité soumise. La page publique de confidentialité a bien été chargée et lue dans CHK lors du cycle précédent : titre et package corrects, version 13 décembre, traitements locaux, achats Google, exports et journaux décrits. Cela ne couvre pas encore un signalement réseau futur.
- TESTÉ : préflight [49404944122](https://github.com/Chasmet/Modeliseur-3d/actions/runs/49404944122) réussi, compilation Java, tests unitaires, 83 tests Node et 5 tests HTTP/SQLite du receiver. Simulation [49404944127](https://github.com/Chasmet/Modeliseur-3d/actions/runs/49404944127) : le changement d'endpoint officiel Maven a résolu le blocage 429, les tests ont réellement démarré. Deux sur trois réussis, échec réel sur `publicNavigationAndLocalStudioBoundary` ligne 74 (réponse WebView locale index.html : statut 0, 200 attendu). Artifact 16815373690. Le présent commit corrige le constructeur de réponse pour les assets studio (200 explicite, cache interdit) et relance les mêmes assertions sans les affaiblir. Encore à confirmer.
- FAIT / TESTÉ LOCALEMENT : correction de la réconciliation Billing après inspection du code. Un résultat Google réussi sans achat vérifié/acquitté ne doit pas conserver un ancien reçu valide obsolète (achat seulement PENDING, reçu invalide, ou absence). Erreur de transport : maintien du cache signé ; les fichiers utilisateur ne sont jamais effacés. Les réponses d'une requête plus ancienne sont ignorées ; le bouton d'achat est désactivé tant que l'achat est en attente ; l'accès examinateur reste utilisable après expiration. Six tests JUnit ajoutés ; 7 assertions du moteur de décision pur exécutées avec le compilateur Java local (passées), aucune transaction réelle. Les tests de CI peuvent encore révéler une erreur d'intégration. Vérifier les achats en attente/annulés, remboursement, restauration, refus d'achat doublon et code review sur la piste interne ; le serveur de vérification reste un verrou.
- Limite de taille officielle actuelle : base 500 MB de téléchargement compressé ; avertissement non bloquant sur réseau mobile au-delà de 200 MB (https://support.google.com/googleplay/android-developer/answer/9859372). L'ancien audit debug était proche du plafond et ne prouve pas l'acceptation du bundle signé final. Rejouer l'audit final.
- BLOQUÉ / RESTANT : hébergement et raccordement Android de signalement IA, prévention, politique mise à jour et Data Safety, formulaires, photos/captures réelles, produit/clé publique/clé upload, AAB, achats et test de l'examinateur. Pas de secret manipulé, pas de changement de la branche personnelle 6.22.0 ni Parloya. Ne pas lever le verrou release ni soumettre tant que ces points ne sont pas prouvés.
