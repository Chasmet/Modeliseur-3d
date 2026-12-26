# Mentions de projets open source

## Modly

La V4.8 reprend des idées d’architecture observées dans le projet open source Modly : séparation du pipeline en étapes, traitement local, génération asynchrone et optimisation progressive des maillages.

Aucun composant Python, Electron ni modèle GPU de Modly n’est embarqué dans l’APK Android. Le moteur mobile reste une implémentation Java/ONNX Runtime distincte, adaptée aux ressources du téléphone.

Based on [Modly](https://github.com/lightningpixel/modly) by [Lightning Pixel](https://github.com/lightningpixel).

Modly est distribué sous licence MIT. Le texte de sa licence est disponible dans son dépôt d’origine.


AndroidX ExifInterface 1.4.2 — Android Open Source Project / Google et contributeurs.
Licence Apache-2.0. Correction locale des huit orientations EXIF dans le troisième atelier.
Source : https://android.googlesource.com/platform/frameworks/support/+/androidx-main/exifinterface/
Licence embarquée : assets/licenses/androidx-exifinterface-Apache-2.0.txt

## Face Mesh (468 points)

Google / The MediaPipe Authors.
Licence Apache 2.0, texte joint dans FaceMesh-LICENSE.txt.
https://github.com/google-ai-edge/mediapipe/tree/master/mediapipe/modules/face_landmark
Modèle https://storage.googleapis.com/mediapipe-assets/face_landmark.tflite
Conversion locale du graphe TFLite vers ONNX FP32 par tools/offline-models/fetch_face.py.
Topologie https://github.com/google-ai-edge/mediapipe/blob/master/mediapipe/modules/face_geometry/data/canonical_face_model.obj
SHA-256 de la source 8bac80443397e113f41a8b565ea72c59390bc031d9defab289dba7bc0c54e618.
Seuls les indices de 898 faces sont conservés, base zéro, entiers 16 bits en
ordre réseau, encodés en base64. Aucun sommet canonique ne remplace le visage.
# glTF Validator

L’atelier Sync Compression embarque `gltf-validator` 2.0.0-dev.3.10, publié par The Khronos Group sous licence Apache-2.0. Le validateur analyse localement le GLB décompressé et produit les erreurs et avertissements de conformité. Les extensions dont la couverture est partielle restent signalées.

Source : https://github.com/KhronosGroup/glTF-Validator

La licence complète et les notices des composants du paquet sont copiées depuis la dépendance verrouillée vers `assets/licenses/gltf-validator.txt` à chaque compilation et consultables dans Sync Crédits.
