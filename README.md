# Sync 3D · Modéliseur 3D 6.19.0

**Sync Atelier** transforme tes photos en modèles 3D. **Sync Motion** ouvre les animations, le terrain d’essai et les commandes personnalisées. [Retrouver les outils et licences](docs/sync-3d/) · [Détails de l’interface](release-notes/6.19.0.md)

## Historique des versions

# Modéliseur 3D 6.16.0 · Animaux et créatures

Dans **Animation GLB**, choisis un type de corps parmi sept profils. Essaie le vol du dragon, les allures des quadrupèdes, le crawl et la brasse. La manette permet aussi d’esquiver des deux côtés.

[Profils, commandes, modèles compatibles et tests](docs/STUDIO_PROFILS_6160.md)

# Modéliseur 3D 6.15.0 · Poings et pieds indépendants

La manette possède deux commandes distinctes. Dans **Coups**, règle les côtés et les doubles pour chaque bouton. Un appui joue un seul geste. Le maintien enchaîne les mouvements. Les deux séries sont exportables parmi les 50 animations locales.

[Utilisation et tests du studio](docs/STUDIO_COUPS_6150.md)

# Modéliseur 3D 6.14.0 · Import direct et liste de mouvements

Ouvre **Animation GLB** puis choisis **Importer du téléphone** ou **Mes créations**. Coche les mouvements sous le personnage, lance **Lire la liste** et enregistre ton GLB. Les 48 animations, cinq packs et les réglages manuels fonctionnent sur l’appareil.

[Prise en main](release-notes/6.14.0.md) · [Catalogue, import et export](docs/STUDIO_ANIMATION_6140.md)

## Modéliseur 3D 6.13.0 · Animation et manette

Choisis **Création GLB** pour retrouver ton atelier ou **Animation GLB** pour essayer ton personnage à pied, en kart, en vol ou dans l’eau. Les 22 mouvements sont proposés sur l’appareil. Valide les actions à conserver et enregistre une copie animée. [Prise en main](release-notes/6.13.0.md) · [Formats, réglages et tests](docs/STUDIO_ANIMATION_6130.md)

## Modéliseur 3D 6.12.0 · Côtés et dos

Dans **Mes créations → Retoucher un GLB TripoSR**, laisse **Côtés et dos** activé pour corriger une copie de ton modèle d’origine. Pour une nouvelle création à partir d’une photo, l’option apparaît avec le relief du visage. [Mode d’emploi](release-notes/6.12.0.md) · [Détails techniques](docs/TRIPO_PROFILS_6120.md)

## Modéliseur 3D 6.11.0 · Cadrage du visage en plein écran

Dans **1 photo · TripoSR**, touche **Améliorer un visage / détail**. Agrandis le visage avec deux doigts, règle chaque bord avec la loupe et vérifie les **Repères** avant de valider. Le moteur contrôle le maillage après le gros plan et protège le visage pendant l’ajustement des profils. [Guide du cadrage et de la finition](docs/TRIPO_CADRAGE_6110.md).

## Retouche des modèles TripoSR de la 6.10.0


Dans **Mes créations**, ouvre **Retoucher un GLB TripoSR** pour lisser une copie du modèle, affiner un visage ou recaler la photo de face. [Utilisation et limites](docs/TRIPO_RETOUCHE_6100.md).

## Crâne et profils de la 6.9.0

**TripoSR avec une photo** — Touche **Améliorer un visage / détail**, cadre un visage de face et choisis **Visage**. L’option avancée **Crâne et profils · oreilles estimées** complète le relief du visage à partir du volume 3D existant. Les parties cachées restent approximatives. Le traitement peut être désactivé séparément. [Réglage, limites et tests](docs/TRIPO_PROFILS_690.md).

## Relief du visage de la 6.8.0


**Nouveau dans 1 photo** — Touche **Améliorer un visage / détail**, cadre un visage de face et choisis **Visage**. Le calcul local combine les 468 repères de Face Mesh, TripoSR et Depth Anything V2. Pour une autre zone, choisis **Autre détail**. [Fonctionnement et contrôles](docs/TRIPO_VISAGE_680.md).

Application Android ARM64. Les modèles TripoSR, IS-Net et Depth Anything V2 sont embarqués dans l’APK. Les fonctions de reconstruction et de lecture des GLB déjà enregistrés restent utilisables en mode avion. Le catalogue distant, les mises à jour GitHub et la connexion facultative à ChatGPT nécessitent un réseau.

## Créer un modèle

- **1 photo** ouvre TripoSR. Cadre le sujet entier sur un fond simple ou utilise un PNG transparent. Pour donner plus de place à un visage dans la texture, ouvre les réglages avancés et sélectionne un gros plan. L’IA estime les parties cachées.
- **4 photos** ouvre Fusion 360°. Utilise une seule pose et une distance constante. Sélectionne les quatre fichiers ensemble, puis touche deux vignettes pour échanger leurs places. Vérifie la face, le dos et les profils droit et gauche avant de valider. Compare les silhouettes avant le calcul long.
- **Rapide** sert à vérifier les formes, **Équilibré** est le préréglage initial de Fusion et **Précis** affine le maillage. Le résultat varie selon la mémoire disponible. L’atelier peut limiter le calcul si Android signale un manque de mémoire, une chauffe ou le mode économie d’énergie.
- Laisse l’atelier ouvert. Touche le statut pour lire les détails. Après le calcul, ouvre le résultat dans le lecteur ou exporte le fichier GLB. Les anciens GLB restent dans **Mes créations**. Les photos de travail sont communes aux modes de l’atelier.

## Installation et contrôles

Utilise l’[APK signé des versions officielles](https://github.com/Chasmet/Modeliseur-3d/releases/latest) ou **Réglages → Vérifier les mises à jour**. Ne désinstalle pas l’application. Le package reste `com.chasmet.modeliseur3d` et le code de version passe de 69 à 70. Les artefacts de test de la branche principale peuvent avoir une autre signature.

Les [notes de version](release-notes/6.7.0.md) et le [protocole de test Android](docs/ATELIER_LOCAL_670.md) décrivent le parcours de validation. Les sections historiques ci-dessous conservent les détails des précédentes versions.

---

# Modéliseur 3D 6.6.4 — amélioration locale TripoSR

Cette version conserve les moteurs et les modèles précédents. Dans l'atelier **TripoSR · 1 seule image**, la nouvelle case **Précision 3D adaptative + finition des faces cachées** est activée par défaut. Elle recherche une grille de maillage adaptée au budget de triangles au lieu de multiplier les réductions fixes de 20 %. Un filtre de couleur léger, bilatéral, ne traite que les vues cachées estimées par l'IA : la face photographiée et le gros plan ne sont pas lissés par ce filtre.

Le nouveau mode utilise plus de CPU et peut prolonger le calcul, mais il **n'augmente pas artificiellement la résolution apprise par TripoSR**, ne crée pas de véritables observations des côtés invisibles et ne garantit pas une meilleure ressemblance. Il est désactivable et utilise la même inférence TripoSR mise en cache ; l'ancienne génération reste disponible pour comparer. Le plafond de triangles, les seuils mémoire, la signature Android et le stockage des projets restent inchangés.

Les tests hors connexion doivent vérifier la géométrie, le filtre colorimétrique, la version Android, le pipeline TripoSR, puis la signature de l'APK avant publication.

# Modéliseur 3D V6.6.1 — puissance maximale et détails locaux

Trois onglets à l’accueil : **2.5D**, **3D** et **TRELLIS**. Le catalogue de 259 assets reste accessible.
Les moteurs locaux, exports et données existants ne sont pas modifiés. Le troisième onglet ouvre uniquement l’atelier local et le lecteur GLB embarqué. Aucun compte, serveur ou téléchargement à la première utilisation.

Les commandes ChatGPT utilisent **TripoSR Précis + IS-Net** par défaut, avec le même import EXIF et le même détourage que l’atelier manuel. La reconstruction reste exécutée sur Android. Les surfaces cachées d’une photo sont estimées ; le nombre de triangles ne suffit pas à mesurer la fidélité.

Le nouveau **serveur MCP direct du téléphone** reçoit les images, garde sa file en stockage privé et sert les GLB sans relais Render. Il nécessite une adresse HTTPS publique et une configuration de la box. Voir [la configuration directe](docs/MCP-telephone-direct.md). Le [relais existant](backend/README.md) reste optionnel, pour conserver la connexion actuelle avant cette configuration. Aucune création de squelette ou d’animation n’est annoncée par les moteurs de modélisation.

## Puissance maximale · TripoSR 1 image

Dans l’atelier **TripoSR 1 image**, choisir **Précis**, **Préserver le détail fin** et **Puissance maximale**. Ce dernier est activé par défaut, mais son budget supérieur exige au moins 8 Go de RAM physique, 2 Go disponibles, un heap Android de 512 Mo et aucun signal de mémoire faible. Le calcul peut alors utiliser jusqu’à 7 threads sur un CPU 8 cœurs, une grille centrée jusqu’à 320 points sur l’axe le plus long et 384 000 triangles (480 000 à partir de 768 Mo de heap). Les volumes de grille restent bornés à 8 ou 12 millions d’échantillons. Sous pression mémoire, le budget habituel s’applique.

**Améliorer un visage / détail** permet de choisir le gros plan. Il réserve 20 % du budget de triangles quand la profondeur locale est active, ajoute progressivement les arêtes prioritaires et vérifie le relief sur chaque face concernée. La surface reste fermée, les coordonnées X/Y et l’arrière restent conservés. Les tables primitives réduisent la mémoire utilisée pour générer le maillage, le lisser et créer ses coutures UV. Les poids TripoSR restent identiques : plus de calcul peut mieux échantillonner la forme et affiner un détail visible, sans garantir la fidélité des surfaces cachées.

## Mise à jour automatique

**Réglages → Mise à jour automatique** affiche la version installée, vérifie les GitHub Releases publiques, télécharge l’APK avec progression et ouvre l’installateur Android.
Aucune clé API ou PAT n’est demandé. Le téléchargement vérifie taille, SHA-256, package, versionCode supérieur et identité du certificat avant l’installation. Android demande l’autorisation d’installer puis une confirmation.
La vérification automatique est périodique (WorkManager, toutes les 12 h sous réserve des contraintes Android) et se fait aussi au démarrage, sans bloquer l’interface.

La publication utilise le GITHUB_TOKEN natif et une identité GitHub Actions OIDC de courte durée. La signature Android existante de **l’APK 6.0.0 fournie le 1 octobre 2026** est conservée dans l’environnement privé Render. Aucune clé privée ne figure dans ce dépôt ni dans l’APK. La publication refuse une identité de signature différente et ne crée jamais une clé de remplacement.

**Attention :** l’APK 5.9.10 du 5 septembre 2026 avait un certificat différent. Sa clé n’est pas dans la sauvegarde V6. Sans cette clé d’origine, une mise à jour directe par-dessus 5.9.10 est impossible. Ne pas désinstaller cette ancienne application pour contourner le conflit : le système de mise à jour refuse cette opération.

## Vérification

CI : `testDebugUnitTest lintDebug assembleDebug`, catalogue/reconstruction historiques, tests d’isolation/révocation MCP, absence de génération GPU distante et test navigateur du lecteur/animations. Les tests ne remplacent pas un essai d’installation sur le téléphone.
La branche `main` et les services Render préexistants restent séparés de cette branche.

## Atelier hors connexion V6.0.6

Le deuxième onglet affiche explicitement le mode original à quatre images (face, dos, droite, gauche). Ses moteurs et son écran de capture restent inchangés. Les onglets utilisent des couleurs contrastées et mémorisent le dernier choix.

Dans le troisième onglet, **Atelier hors connexion** propose désormais quatre photos : face, dos, profil droit et profil gauche. Chaque photo possède une copie privée, un détourage et une profondeur optionnelle distincts. Les quatre silhouettes sont normalisées à une hauteur commune en conservant leurs proportions, puis intersectées en une enveloppe volumique fermée. Les quatre photographies sont projetées sur les faces correspondantes d'un atlas GLB. Les photos doivent montrer le même objet entier dans la même pose. Cette enveloppe reste approximative et ne restitue pas tous les creux invisibles : ce n'est pas une inférence TRELLIS complète.

Grilles quatre vues 64/88/112, extraction séquentielle et deux threads pour les IA successives, au plus 120 000 triangles et texture de 1 024 × 1 024. La grille est réduite avec un petit budget mémoire Java ou un maillage trop complexe. La profondeur des profils est réglable entre 65 et 135 %. Aucun réseau ni téléchargement de poids à l'utilisation. Les quatre vues sont requises pour générer dans ce mode, sélectionné par défaut ; import, rotation et cache sont indépendants. Le thème local reste lisible en mode nuit Android.

L'option une image conserve le volume, relief et objet de révolution antérieurs, ainsi que la photo importée et tous les anciens GLB. Les moteurs et écrans des deux premiers onglets restent inchangés.

Les GLB sont enregistrés dans le stockage privé du téléphone, disponibles dans la galerie locale, affichés avec le lecteur embarqué et exportables via le sélecteur de documents Android. Le parcours serveur a été retiré du troisième onglet. Les commandes MCP passent par le service Android, sans dépendre de cet atelier.

V6.0.6 : versionCode 42, même applicationId et certificat V6.0.0/V6.0.1. Les projets existants restent conservés.


### Fonctions locales 6.0.6

- Vérification visuelle du détourage avant génération ; PNG détouré conservé et réutilisé lorsque seuls la forme, l’épaisseur ou le détail changent. Import/rotation ou changement de méthode/tolérance invalident ce cache.
- Objet rond à 360° : profil de révolution fermé pour bouteilles/vases verticaux et symétriques ; profils lissés, texture issue de l’image, moins de 20 000 triangles. Ce mode ne convient pas aux personnages ou objets asymétriques et ne déduit pas une face cachée réelle.
- Arrêt après l’étape en cours, une seule opération à la fois, durée et taille affichées, grilles limitées et réglages/modèles conservés.
- Tests Android : connexions sortantes interdites pendant l’inférence CPU IS-Net réelle, la génération des trois formes, la sauvegarde, la reprise et l’accès aux ressources privées du lecteur. Validation GLB et rendu couleur dans un navigateur séparé. Pas de mesure sur téléphone physique revendiquée.


### Profondeur IA locale

Depth Anything V2 Small FP32 (Apache-2.0) est maintenant réellement embarqué dans l’APK, en plus d’IS-Net. Les poids de 99,1 Mo sont téléchargés et vérifiés uniquement pendant la compilation, jamais par l’application. Révision ONNX Community figée `64fe43eba7f8a384b02fe3fadaa26cbba35548d8`, SHA-256 `afb6a5c28f3b6bf1618c6e43f02073ef9dfdc70e937502d51603e57b0a1df10c` ; licence et attribution dans `assets/licenses`.

Le troisième onglet estime séparément la profondeur relative de chacune des quatre vues, ou de la face visible en mode une image sur CPU (deux threads), puis forme un relief ou un volume fermé. Ce calcul est optionnel et ses résultats sont sauvegardés dans une carte locale de 128 × 128 valeurs. Changer le détail ou l’épaisseur réutilise cette carte. Les sessions de détourage et de profondeur sont fermées successivement, pour éviter de garder les deux réseaux chargés ensemble. Le mode de révolution déduit son épaisseur de la silhouette et désactive la profondeur IA.

La face cachée reste une approximation : ces deux IA ne constituent pas une génération TRELLIS complète. Le moteur de profondeur historique garde ses paramètres par défaut ; seul l’atelier utilise le nouveau constructeur avec budget CPU explicite. Les performances sur l’appareil physique restent à mesurer.

Le lecteur limite les rafraîchissements à 30 FPS pendant les mouvements et animations ; une scène au repos est redessinée uniquement lorsqu’elle change.


### Atelier IA local 6.3.0

VersionCode 46, package `com.chasmet.modeliseur3d`. Les deux moteurs d’origine restent conservés. Le troisième atelier utilise les quatre photos avec TripoSR embarqué sur CPU, puis une fusion propre à l’application. TripoSR reste entraîné sur une image ; ce moteur ne remplace pas une acquisition photogrammétrique complète et n’est pas TRELLIS.

- Import avec les huit orientations EXIF via AndroidX ExifInterface (Apache-2.0), rotation et miroir indépendants par vue. Les PNG détourés gardent leurs bords semi-transparents.
- Recalage **2D limité** des silhouettes opposées : décalage maximal quatre pixels sur une grille 96², échelle ±4 %. Les champs appris sont placés suivant les contours mesurés. Ce recalage ne récupère pas les caméras en perspective. Une tolérance d’environ un pixel limite les coupures dues aux petits écarts de contours ; les poses différentes restent une limite.
- Projection des quatre photos avec cartes de profondeur de visibilité 256², interpolation et raccords pondérés. Atlas 2048². Le contrôle Géométrie sans texture permet d’examiner la forme ; Maillage expose sa triangulation.
- Projets nommés, version et moteur dans les métadonnées `extras` des nouveaux GLB. Les exports historiques des deux autres modes restent identiques.
- Cache neuronal partiellement corrompu reconstruit par vue, nettoyage optionnel des calculs sans supprimer photos/GLB/poids, CPU maintenu éveillé pendant le travail. Une rotation d’écran conserve l’atelier. Après une fermeture par Android, relancer Générer réutilise les étapes déjà mises en cache ; le calcul ne reprend pas automatiquement en arrière-plan.

Vérifications ajoutées : recalage avec écart connu et espace entre les jambes, distance signée avec trou, rejet d’une surface masquée, proportions et fermeture d’un ellipsoïde, huit orientations EXIF, alpha PNG, métadonnées GLB et réparation réelle du cache neuronal. Les connexions sortantes sont interdites pendant les inférences du test TripoSR. Ces références synthétiques ne mesurent pas la fidélité sur les photos d’un utilisateur, ni la vitesse et la chauffe sur son téléphone.

Pour lancer toutes les vérifications Android de bureau : `./gradlew --no-daemon -PofflineSmoke testDebugUnitTest`. Les dépendances de test et les fixtures ne sont pas intégrées à l’APK.

### Connexion ChatGPT en arrière-plan (6.3.8)

Sur l’accueil, le bouton **Connecté / Déconnecté** active le service Android persistant. Une notification permet de suivre le calcul et de déconnecter le relais. La connexion et les commandes locales continuent pendant YouTube, Netflix, ChatGPT et après fermeture de l’écran ou retrait des applications récentes. Aucun écran partagé n’est nécessaire. La première activation demande l’autorisation des notifications sous Android 13+.

Déconnecter arrête la réception et suspend le travail aux points d’arrêt du moteur. Commande, images, caches IA et GLB déjà sauvegardés sont conservés ; reconnecter reprend automatiquement. Le GLB est enregistré sur le téléphone avant son transfert au relais. Le service redémarre après une interruption de processus quand Android le permet. Un arrêt forcé, l’arrêt via le gestionnaire Android, l’extinction du téléphone ou certaines restrictions du constructeur peuvent arrêter le service : rouvrir l’application pour reprendre.


## V6.6.3 : préparation photo renforcée dans TripoSR, 100 % locale

TripoSR reste le moteur principal (une ou quatre images). Une case optionnelle active un renforcement des contours avant l'encodage ONNX local : conservation exacte de la silhouette alpha et de la photo originale pour les textures GLB, traitement borné et compatible avec le cache IA. Un bouton utilise la détection faciale Android locale, avec repli sur la sélection de détail manuelle et le gros plan Depth Anything V2 déjà existant. Aucune clé, aucun serveur GPU, aucune suppression de projet. Les poids TripoSR ne sont pas remplacés et la fidélité géométrique n'est pas garantie par ce filtre.
