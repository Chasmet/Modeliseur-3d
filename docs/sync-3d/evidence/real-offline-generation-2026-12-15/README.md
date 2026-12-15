# Génération 3D réelle hors ligne — preuve du 15 décembre 2026

Workflow [49461449786](https://github.com/Chasmet/Modeliseur-3d/actions/runs/49461449786), artifact 16843470437, commit testé `2f2e51a6e49a1b6cd0581deeb65d9547d30dea33`. Archive originale SHA-256 `3881da064c88bbd93d2073aa63eb472996c88ef60903b2cd214ac995904aec52`, téléchargée puis inspectée. Les PNG et JSON de ce dossier sont les originaux extraits, pas des copies recomposées.

- Candidat public 6.19.0, package com.sync30.sync3d, APK debug x86_64, Android 35 émulateur CI jetable. Aucun achat Play, release ni appareil réel.
- Image d'entrée : vase synthétique bénin (non personnel), sélectionné par le sélecteur Android réel.
- Mode avion et réseau par défaut absent confirmés avant UI, avant calcul, après calcul et après ouverture du viewer. INTERNET absent dans le manifeste audité.
- TripoSR réellement exécuté en aperçu, 74,28 s sur cet émulateur (temps de génération du script), 64,229 s pré-export, 238 648 triangles, texture 1536 × 1024, GLB 7 694 300 octets, SHA-256 `bf4b3d601aee0fec73742d50c4c1e2e96ac9b7245e34f19ae7e56cc5e6082f6c`. Fichier brut vérifié dans l'artifact, non dupliqué dans Git pour ne pas gonfler le dépôt. Artifact conservé par CI selon sa rétention.
- Trois captures originales 1080 × 1920, empreintes vérifiées, ouvertes visuellement. Le profil du vase reconstruit présente des irrégularités visibles: preuve du fonctionnement, pas de qualité parfaite ni de performance appareil. Aucune capture déposée sur Play et ne pas traiter ces diagnostics comme une validation de qualité commerciale.

Ce test valide un parcours local concret pour une seule image. Il ne garantit pas les autres parcours ni l'exactitude des surfaces cachées, ni la prévention IA, ni la conformité finale.