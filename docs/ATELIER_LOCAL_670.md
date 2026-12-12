# Contrôle de l’atelier local 6.7.0

## Mesure reproductible sur JVM

La grille synthétique 128 × 128 × 128 représente un ellipsoïde asymétrique. Sur la JVM Java 17 de développement, la médiane de 11 exécutions après cinq passages de chauffe était de 108,6 ms en 6.6.7 et de 23,0 ms en 6.7.0. Les deux sorties contenaient 93 368 triangles, avec les mêmes empreintes Java des positions, normales et indices. Ce test isole le maillage d’un champ existant. Il exclut le détourage, le décodage IA, les textures, le stockage et le lecteur. Ces durées ne prédisent pas celles d’un appareil Android.

Depuis la racine, avec un JDK 17, exécuter le même banc sur chacune des deux révisions en conservant le fichier de mesure.

```bash
pkg=com/chasmet/modeliseur3d/model
mkdir -p build/mesure
javac -encoding UTF-8 -d build/mesure \
  app/src/main/java/$pkg/MeshData.java \
  app/src/main/java/$pkg/MeshEdgeMap.java \
  app/src/main/java/$pkg/OfflineHullMesher.java \
  validation/java/$pkg/MeshBench.java
java -Xmx384m -cp build/mesure com.chasmet.modeliseur3d.model.MeshBench
```

## Validation fonctionnelle

```bash
./gradlew -PtripoSourceCheckOnly :app:testDebugUnitTest
./gradlew :app:lintDebug :app:assembleDebug
python3 tools/offline-models/check_apk.py app/build/outputs/apk/debug/app-debug.apk
./gradlew -PofflineSmoke :app:testDebugUnitTest
```

La compilation complète nécessite les dépendances de conversion de `tools/offline-models/requirements.txt`, Python 3.12, Node.js et le SDK Android. Les tests de reconstruction utilisent les modèles embarqués avec les connexions réseau bloquées. Le test du gestionnaire de versions télécharge volontairement la version publique. Le test facultatif de comparaison visuelle demande une image locale dans `MODELISEUR_VISUAL_IMAGE`.

## Sur un téléphone Android ARM64

1. Avant mise à jour, noter le nom d’un projet existant, exporter son GLB et relever les réglages. Vérifier la signature APK dans le job de publication. Installer par-dessus la version précédente. En cas de signature refusée, conserver la version installée.
2. En mode avion, ouvrir l’ancien GLB, vérifier les textures et le dernier projet. Lancer une reconstruction sur une nouvelle photo, puis relancer avec le même détourage et la même qualité. Vérifier la reprise du cache et l’absence de second encodage dans les diagnostics.
3. Importer quatre vues, inverser deux vignettes avant validation et contrôler l’ordre. Annuler un deuxième import avant validation. Les quatre vues précédentes doivent rester intactes. Comparer les silhouettes et vérifier le modèle en vue de face, de dos et de profil.
4. Essayer Rapide puis Précis avec les mêmes sources. Noter la grille, la taille de texture, les triangles, la durée totale et le mode économie d’énergie. Comparer les médianes de trois calculs à température similaire, en séparant premier calcul et cache chaud. Pour suivre la mémoire pendant chaque étape, utiliser `adb shell dumpsys meminfo com.chasmet.modeliseur3d`, ligne TOTAL PSS, et relever le maximum observé.
5. Arrêter un calcul, reprendre l’atelier, puis ouvrir et exporter un ancien GLB. Dans le lecteur, tester le zoom, le recentrage, la rotation automatique, le passage en paysage et la mise en veille. Reconnecter le réseau pour vérifier **Réglages → Mise à jour automatique**.

Les essais JVM, Robolectric et WebGL ne certifient ni la température ni l’autonomie réelle. Vérifier notamment la compatibilité des bibliothèques ONNX avec la taille de page mémoire de l’appareil cible.
