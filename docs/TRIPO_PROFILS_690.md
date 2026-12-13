# Crâne et profils · Modéliseur 3D 6.9.0

## Utilisation

Dans **1 photo · TripoSR**, importe la photo d’origine et touche **Améliorer un visage / détail**. Cadre une seule tête de face, des deux joues au menton en incluant le front. Sélectionne **Visage**, puis **Générer sur ce téléphone**. Ce mode active le relief du visage et, par défaut, le traitement du crâne. Le curseur du détail commence à 70 % sur une nouvelle installation. Le réglage de chaque utilisateur est conservé.

Les oreilles et l’arrière du crâne sont des estimations. Les cheveux, les casques et les accessoires peuvent donner de mauvaises hypothèses. Dans ce cas, ouvre les options avancées et décoche **Crâne et profils · oreilles estimées** pour conserver le traitement du visage de la 6.8.0. Pour un objet, choisis **Autre détail**. Les GLB précédents restent disponibles. La nouvelle géométrie nécessite de recalculer depuis une photo.

## Calcul local

- Le calcul réutilise TripoSR, Depth Anything V2 et les 468 repères Face Mesh existants. Il ne télécharge aucun poids supplémentaire sur l’appareil.
- Après validation du visage, les yeux et les joues fournissent le centre et l’échelle. Le moteur mesure ensuite les dimensions du volume local. Un échantillonnage insuffisant, une pose trop inclinée ou une profondeur incohérente empêchent l’extension aux côtés.
- L’ajustement progressif combine une enveloppe ovale bornée, un relief latéral pour les oreilles et un lissage sur les triangles adjacents. La vérification compare les orientations, les aires et les longueurs des arêtes à celles du modèle juste après la correction du visage. En cas d’échec persistant, les positions de ce dernier sont conservées. Aucune subdivision supplémentaire du crâne n’est nécessaire.
- La texture utilise le cadrage d’origine pour la photo et la nouvelle géométrie pour la visibilité. Le raccord des tempes et de l’arrière emploie les couleurs médianes de zones du front, des tempes et des joues, ainsi que des variations de luminosité locales. Quand les échantillons sont insuffisants, les couleurs de TripoSR restent disponibles.
- Les commandes MCP existantes gardent leur fonctionnement. Pour activer cette extension, envoyer une image TripoSR, un cadre normalisé valide dans detail_region, face_relief et head_completion à true, avec une force de détail positive. Les métadonnées du GLB indiquent headCompletionRequested et headCompletionUsed. Le résumé précise si le raccord chromatique est appliqué.

## Contrôles de livraison

Le dépôt Chasmet/Modeliseur-3d conserve les sources de l’application sur main et la publication sur agent/trellis-third-tab-auto-update. La révision précédente est sauvegardée sur backup/tripo-680-before-head-690. Cette APK personnelle conserve com.chasmet.modeliseur3d, ABI arm64-v8a, SDK min 21 et cible 34, versionCode 72 et certificat de signature SHA-256 29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335. Publication GitHub indépendante de Google Play.

Les tests du maillage couvrent les zones protégées, les ornements latéraux, les triangles invalides et l’annulation. Le test facultatif TripoFaceAndroidTest génère trois GLB en local avec la même grille, sans relief du visage, avec le visage seul, puis avec les profils. Il exige un PNG local dans MODELISEUR_FACE_INPUT et quatre coordonnées normalisées au format JSON dans MODELISEUR_FACE_CROP. Les photos et exports personnels restent hors du dépôt.

Sur téléphone, ouvrir un ancien projet, traiter la même photo de face avec puis sans l’option en mode avion, contrôler les deux profils et le dos, tester un visage partiellement couvert et un objet, arrêter puis relancer le calcul. Relever la durée, la mémoire et la chauffe en conditions réelles.
