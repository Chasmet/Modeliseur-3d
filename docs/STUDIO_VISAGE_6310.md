# Sync 3D · Visage dans Sync Motion · 6.31.0

21 décembre 2026 · Sync 30 Numérique · APK personnelle GitHub · versionCode 95

## Prise en main

1. Dans Sync Motion, touche le nom du profil en haut à gauche. Dans Sync Démo → Bipèdes, choisis Visage, juste sous Humain.
2. Sur le buste de démonstration, touche la flèche de « Balayer du regard ». Passe en Gros plan pour voir les yeux précéder la tête. Essaie ensuite « Clin d’œil gauche », « Hausser les épaules » et « Rafale ». Les pointes des cheveux suivent les racines avec un léger retard.
3. Touche le nom d’un mouvement pour choisir l’une des 15 nuances. Le menu regroupe 35 mouvements et 20 poses fixes. Régler permet d’ajuster séparément l’expression, le regard, l’articulation, la respiration et les cheveux.
4. Pour ton propre GLB, choisis Visage avant Importer. Vérifie que le personnage se tient droit, de face. Après la création des articulations, ouvre Régler → Repères → Agrandir. Ajuste les deux yeux, le centre des lèvres et la racine des cheveux, puis touche Appliquer. Mets le mouvement des cheveux à zéro sur un crâne chauve.
5. Coche les mouvements voulus puis choisis Exporter GLB. Rouvre la copie dans le studio pour contrôler le cadrage et les mouvements.

## Limites

Le modèle de démonstration est un buste stylisé avec 28 articulations. Sur un modèle importé, le placement est estimé. Des yeux peints, des cheveux soudés au torse ou des proportions inhabituelles réduisent la précision. Sur les yeux peints, un clignement peut rester partiel. Les mouvements de parole, de chant et de rap sont préanimés et muets. Il n’y a pas de capture caméra ou d’analyse de bande-son dans ce profil.

Pour un GLB compatible contenant déjà des expressions, « Créer une copie et animer » reprend sa forme de base. Les expressions et animations précédentes restent dans l’original. Elles ne sont pas transférées dans cette nouvelle copie.

## Suivi Android

- Dépôt Chasmet/Modeliseur-3d, branche agent/trellis-third-tab-auto-update, code de la version 661a73ff2f52e1cac6c7bab13098f922e4a3cdc1.
- Sauvegarde backup/sync3d-avant-visage-20261221 sur 2c3842dd29f4f0c6c40aafad15d3bb27a7908daa, version 6.30.0 (94).
- APK personnelle com.chasmet.modeliseur3d, arm64-v8a, SDK minimum 21, cible 34. Aucune nouvelle permission.
- Certificat public SHA-256 29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335.
- Version publique com.sync30.sync3d, branche work/sync3d-play, inchangée. Aucun envoi à Google Play. État de la Play Console non vérifié pour cette mise à jour personnelle.

## Vérifications

- Studio dans la compilation finale, 189 tests réussis. Vérifications ciblées du profil, 9 tests réussis. Aperçu mobile simulé sous Chromium avec WebGL, export, réouverture, réglages et retour à Humain. Transfert des octets vérifié avec un pont Android simulé.
- Cinq modèles importés, dont un avec expressions intégrées. GLB de démonstration contrôlé dans Three.js et le validateur Khronos. Les 35 mouvements et 20 poses sont présents dans le fichier de démonstration, sans erreur ni avertissement.
- [Compilation Android](https://github.com/Chasmet/Modeliseur-3d/actions/runs/50894754073) et [version GitHub](https://github.com/Chasmet/Modeliseur-3d/releases/tag/v6.31.0). Tests Android, lint, modèles embarqués et signature réussis. L’APK téléchargée a la même empreinte et le même certificat que la version contrôlée par le workflow.
- Modeliseur-3D-6.31.0.apk · 530076572 octets · SHA-256 48a167259215730b08892be81d957cdf372ab3872f193d51d73297e96802810d.

## À contrôler sur téléphone

L’essai sur HONOR physique reste à faire. Mettre à jour sans désinstaller, vérifier la conservation des créations, tester l’import d’un buste, le réglage tactile des repères, la fluidité en gros plan et la lecture du GLB exporté.
