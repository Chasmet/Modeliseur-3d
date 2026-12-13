# Retoucher un GLB local avec Modéliseur 3D 6.10.0

## Dans l’application

1. Ouvre **1 photo · TripoSR**. Pour refaire la projection de la texture, importe la photo de face d’origine et choisis le même détourage que lors du premier calcul.
2. Sous **Mes créations**, touche **Retoucher un GLB TripoSR**. Choisis une création locale ou un fichier exporté.
3. Règle la force entre 1 et 100 %. Active **Affiner le visage** uniquement pour un visage déjà sélectionné en gros plan lors de la génération. Si les repères sont trop incertains, le lissage général reste disponible.
4. Si tu veux corriger la texture, vérifie la photo affichée avant d’activer **Recaler la photo de face de l’atelier**. La vérification de ressemblance des couleurs est indicative. Deux images proches peuvent passer le contrôle.
5. Touche **Créer la copie**, puis **Ouvrir en 3D**. Contrôle les deux profils et le dos. Pour tester une autre force, sélectionne l’original.

## Portée et limites

Le lecteur accepte les exports statiques TripoSR à une photo avec la structure d’atlas de cet atelier. Il vérifie la scène, le format des tableaux, les indices, les nombres, le PNG et ses dimensions. La limite du fichier est de 64 Mio. Les animations, les autres moteurs et les GLB génériques ne sont pas pris en charge. La copie de travail est privée, l’export ne remplace jamais le fichier source. Le traitement ne requiert pas de réseau.

Le lissage réunit provisoirement les sommets de position identique, maintient les coutures UV dans la sortie et contrôle l’orientation des triangles. Le relief facultatif se fonde sur la septième zone de l’atlas dont le rapport largeur sur hauteur est estimé par régression. Deux détections indépendantes à des cadrages différents doivent concorder en cas d’échec au premier cadrage. La correction du crâne est désactivée sur les gros plans déjà projetés.

Le contrôle compare les franchissements francs d’une face par une arête. Les contacts tangents, les chevauchements coplanaires et l’aptitude à l’impression 3D ne sont pas certifiés. Quand le coût, la mémoire ou la structure du modèle empêchent la vérification, la géométrie d’origine est conservée. Le contrôle des nouvelles générations est réalisé avant l’affinage du gros plan. Celui des GLB retouchés intervient après l’ajustement du visage.

Le recalage de la photo lisse la variation de position et de largeur sur les lignes voisines. Les surfaces cachées ne sont pas repeintes à partir de la face avant. Des erreurs restent possibles sur les objets très occultés. Les roues, mèches, mains et autres éléments soudés par la reconstruction initiale ne sont pas séparés par un lissage.

## Contrôles de livraison

- Tests de géométrie, recalage, repères du visage, lecture, refus d’un fichier incompatible et conservation de l’original. La commande de validation Android est `./gradlew -PofflineSmoke testDebugUnitTest`.
- Comparaisons privées sur trois GLB de versions précédentes. Aucun modèle, cliché ou chemin personnel dans les sources publiées.
- Tester sur appareil en mode avion, en important un ancien GLB et avec une image de référence. Contrôler l’arrêt, le redémarrage, la galerie, la taille et la mémoire consommée.
- APK personnelle GitHub, com.chasmet.modeliseur3d, versionCode 73. Conserver la clé de signature historique. Cette livraison est indépendante de Google Play.
