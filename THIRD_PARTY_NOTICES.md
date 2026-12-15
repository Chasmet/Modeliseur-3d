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
Preuve de provenance : [registre de modèles Google MediaPipe v0.8.11, commit 6cdc6443b6a7ed662744e2a2ce2d58d9c83e6d6f](https://github.com/google-ai-edge/mediapipe/blob/6cdc6443b6a7ed662744e2a2ce2d58d9c83e6d6f/docs/solutions/models.md#face-mesh), associant précisément cette URL au modèle sans attention, et à la carte historique `facemesh-mc`.
Carte historique « Model Card MediaPipe Face Mesh (Release Nov 2020) » : copie miroir [PDF, commit b21edf4cb60c5a2dac627d33839a467396df2326](https://github.com/hugocornellier/face_detection_tflite/blob/b21edf4cb60c5a2dac627d33839a467396df2326/doc/model_cards/face_landmark_model_card.pdf), SHA-256 `0dac020ec48950771cddb250ff6775dd48e879d137e64af2c98f4605f294d0d7`. Page 1 : auteurs Google, modèle daté 10 octobre 2018, entrée 192×192, 468 landmarks ; page 2 : licence Apache 2.0. Ce PDF miroir (ré-enregistré en 2026) n'est pas le PDF officiel téléchargé directement ; le lien historique court n'a pas répondu. Ne pas le confondre avec la carte V2 478 points. Le binaire TFLite téléchargé par le script est vérifié à SHA-256 `1055cb9d4a9ca8b8c688902a3a5194311138ba256bcc94e336d8373a5f30c814` ; port ONNX `900ddb0198ee7c17d018d1920d85ba886031fcb3521bf8327c2335dd5fd6be6b`.
Conversion locale du graphe TFLite vers ONNX FP32 par tools/offline-models/fetch_face.py.
Topologie https://github.com/google-ai-edge/mediapipe/blob/master/mediapipe/modules/face_geometry/data/canonical_face_model.obj
SHA-256 de la source 8bac80443397e113f41a8b565ea72c59390bc031d9defab289dba7bc0c54e618.
Seuls les indices de 898 faces sont conservés, base zéro, entiers 16 bits en
ordre réseau, encodés en base64. Aucun sommet canonique ne remplace le visage.
