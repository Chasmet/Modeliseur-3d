# Modéliseur 3D 6.8.0 · suivi technique Sync 30 Numérique

## Livraison Android

- Le dépôt Chasmet/Modeliseur-3d conserve le code de l’application sur main et la publication signée sur agent/trellis-third-tab-auto-update. La branche backup/tripo-670-before-face-680 conserve la révision de publication précédente.
- L’APK GitHub ARM64 utilise com.chasmet.modeliseur3d, versionCode 71, minSdk 21 et targetSdk 34. Aucun changement de permission, de dossier de projets ou de clé. Le certificat attendu a pour empreinte SHA-256 `29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335`.
- Les contrôles de publication utilisent le workflow signé existant. L’APK de compilation locale ne doit pas servir de mise à jour. La piste Google Play reste indépendante.

## Traitement d'une image

Le bouton de cadrage est accessible directement sous la qualité. **Visage** active les repères, **Autre détail** conserve l’assistant de profondeur. Le réglage avancé permet de désactiver le traitement du visage. Les anciennes commandes MCP conservent leur comportement. Une commande directe peut demander `face_relief: true` avec une seule photo TripoSR et un `detail_region` normalisé dans le détourage.

1. Le cache TripoSR reste réutilisable. En mode adaptatif avec lissage, une bande linéaire autour du seuil de densité et un filtre séparable en place stabilisent l’intersection du maillage en conservant le signe des échantillons. Le budget de triangles reste celui de l’appareil.
2. Après la fermeture du modèle de profondeur, le moteur ONNX existant lit un recadrage carré de 192 pixels. Le modèle Face Mesh est embarqué. Aucun abonnement ni transfert de l'image n'est nécessaire. Les 468 points restent en mémoire et ne sont pas joints au GLB.
3. Le score de présence, les proportions et la position des yeux et du nez conditionnent l’ajustement. Les 898 triangles de référence servent à interpoler le relief prédit. Le moteur raccorde celui-ci au volume TripoSR par décalage médian et atténuation aux bords.
4. Le déplacement affecte uniquement la profondeur de la zone frontale visible. Le solveur vérifie l’orientation et limite les différences de déplacement le long des arêtes. Il réduit la correction si nécessaire et conserve le gros plan standard si la convergence échoue. Le GLB de l’atelier indique `faceReliefRequested` et `faceReliefUsed`.

Un visage de profil, masqué, très petit ou dessiné peut être rejeté. Les oreilles, les cheveux et le dos restent des estimations quand la source ne les montre pas. La correction ne fournit ni mesures biométriques exactes ni squelette d’animation.

## Vérification

La compilation complète utilise Python 3.12 et les dépendances épinglées de tools/offline-models/requirements.txt. La conversion du modèle Google vérifie les empreintes des poids source et du graphe ONNX final. Les mentions et la licence se trouvent dans les ressources Android.

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python3 tools/offline-models/check_apk.py app/build/outputs/apk/debug/app-debug.apk
./gradlew --no-daemon -PofflineSmoke :app:testDebugUnitTest
```

Le test facultatif TripoFaceAndroidTest.sameNeuralGridWithAndWithoutFaceFit prend un PNG détouré local dans MODELISEUR_FACE_INPUT et un tableau JSON de quatre coordonnées normalisées dans MODELISEUR_FACE_CROP. Il génère deux GLB dans le dossier de compilation local. Il vérifie le budget, l’absence de triangles dégénérés, les coordonnées projetées, l’orientation et l’étirement maximal entre les deux sorties. Ne pas versionner les entrées, les caches ou les GLB privés.

Pour la recette sur téléphone, ouvrir un projet existant, créer une nouvelle version en mode avion, comparer les angles 0°, 45° et 90°, tester un autre détail, contrôler le dos, l’annulation et la réouverture du GLB. Reconnecter le réseau pour vérifier la mise à jour. Le temps et la chauffe doivent être relevés sur l’appareil.
