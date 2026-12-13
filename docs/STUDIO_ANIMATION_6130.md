# Studio local · 6.13.0

## Première séance

1. Choisir **Animation GLB** pour essayer le robot. Toucher **Importer** pour choisir une création ou un fichier du téléphone. Le menu principal donne aussi accès à la dernière création.
2. Choisir une action. Pincer pour zoomer, faire pivoter le personnage, contrôler le profil et le dos. Faire une pause et déplacer le curseur pour inspecter les appuis.
3. Sur un modèle brut, afficher **Squelette** puis utiliser **Ajuster** pour modifier la hauteur des épaules, du bassin et des genoux ou la largeur des épaules. Créer une copie avant de changer de personnage, car les réglages de la séance sont temporaires.
4. Essayer **Tester à la manette**. Le joystick pilote le personnage. Le second doigt déclenche un geste. Glisser sur la scène pour déplacer la caméra. Le bouton de retour ramène au montage.
5. Contrôler la vitesse de chaque mouvement de 0,50 à 1,75 fois la vitesse normale. Pour un jeu qui gère déjà la gravité, décocher **Saut avec hauteur** pour éviter un double saut vertical.
6. Valider les 22 actions ou une sélection. **Action en cours** isole le mouvement affiché. Pour conserver des animations déjà présentes, cocher la conservation et désélectionner les noms à garder intacts. Un mouvement choisi remplace la piste homonyme dans la copie.
7. Générer et enregistrer sous un nouveau nom, puis rouvrir le fichier dans un lecteur prenant en charge les animations glTF.

## Mouvements et manette

| Famille | Noms des clips GLB |
| --- | --- |
| À pied | idle, walk, run, jump, crouch, crouch_walk |
| Action | attack_melee, attack_energy, defend, dodge, roll, hit |
| Exploration | drive, fly, hover, swim, climb, land |
| Gestes | wave, dance, rap, defeat |

La manette permet de courir et sauter, de s’accroupir ou d’esquiver, de piloter le kart, de voler entre les anneaux et de plonger puis remonter à la surface. Les commandes de la console restent disponibles indépendamment de la sélection à exporter. Le GLB contient le personnage et ses clips. Le déplacement horizontal, les commandes, les véhicules et le décor de démonstration restent gérés par la console. Le terrain ne teste pas les collisions avec chaque obstacle.

## Fichiers et limites

- GLB 2.0 autonome, 64 Mio maximum en entrée et en sortie, une primitive triangulée et indexée, textures PNG ou JPEG intégrées ou couleurs de sommets. Pas de ressource externe, compression Draco ou cible de morphing.
- Bipède debout, axe Y vertical, face vers +Z, jambes et bras dégagés. Un squelette compatible est réutilisé. Sinon, sur un maillage statique, le studio estime 20 articulations et les poids d’influence. Un squelette non compatible est refusé pour préserver l’original.
- Les bras soudés au torse et les vêtements longs peuvent se déformer ou traverser le sol. Les quadrupèdes et les véhicules seuls ne sont pas pris en charge comme personnages.
- Le studio nécessite WebGL 2 dans Android System WebView. Le lecteur, les mouvements, les réglages et le calcul du GLB sont embarqués. Les imports sont limités à des sélections locales, les échanges avec la page passent par des chemins internes contrôlés. Le choix du fichier de sortie utilise le sélecteur Android.

## Reproduction des contrôles

Depuis tools/viewer, exécuter `npm ci`, `npm run studio` puis `node --test studio.test.mjs`. Comparer les trois ressources reconstruites dans app/src/main/assets/studio. Depuis la racine Android, exécuter `./gradlew -PofflineSmoke testDebugUnitTest` avec les modèles hors ligne du projet.

Sur appareil, vérifier en mode avion le démarrage, l’import, le double toucher simultané joystick et saut, le passage en paysage, la reprise après veille, l’annulation du sélecteur et la réouverture de la copie. Contrôler les clips séparément dans Godot et vérifier le retour aux anciennes créations.
