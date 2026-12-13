# Animation locale · 6.14.0

## Import sur Android

**Importer du téléphone** demande directement un document local à Android. Le sélecteur accepte toutes les extensions afin que les fichiers GLB dont le type est inconnu restent accessibles. Si le sélecteur manque, une seconde méthode est tentée. On peut aussi y accéder par le bouton **?**. **Mes créations** présente uniquement les projets déjà enregistrés dans l’application.

La lecture se fait depuis un flux de contenu Android avec une limite de taille sur les octets réellement lus. L’application contrôle le format puis vérifie la structure et le maillage dans le studio. Les fichiers d’origine ne sont pas modifiés. Le modèle d’essai reste disponible dans le menu d’aide.

## Choisir les mouvements

Les 48 actions sont cochées à l’ouverture. Touche **Aucun**, puis coche une action pour la voir. Le triangle de lecture permet de regarder une action sans l’ajouter. Une case décochée retire le mouvement de la sélection. La loupe permet de rechercher un mouvement par son nom ou par un verbe courant. Les en-têtes permettent de sélectionner une famille entière.

| Pack | Nombre de mouvements |
| --- | ---: |
| Essentiels | 8 |
| Aventure | 16 |
| Combat | 16 |
| Vol et conduite | 8 |
| Danse et scène | 9 |

Un pack remplace le choix actuel et en lance la lecture. Il reste modifiable. **Lire la liste** joue chaque action une fois dans l’ordre du catalogue. La manette conserve ses commandes et son accès aux gestes. Le GLB généré contient des clips séparés pour un moteur de jeu.

Le mode **Manuel** permet d’isoler l’action en cours, de régler sa vitesse de 0,5 à 1,75, de parcourir le mouvement ou de le passer en boucle. Utiliser **Ajuster** pour modifier les articulations estimées sur un personnage brut. Pour un moteur qui gère la gravité, le réglage de hauteur concerne les deux sauts. Le saut en avant comporte un déplacement vers +Z. Chaque tour sur place pivote de 360 degrés.

## Catalogue de clips

| Famille | Noms dans le GLB |
| --- | --- |
| Déplacements | idle, walk, run, sprint, walk_back, strafe_left, strafe_right, turn_left, turn_right |
| Sauts et postures | jump, jump_forward, land, fall, crouch, crouch_walk, crawl, kneel, sit, stand_up |
| Action | attack_melee, attack_energy, punch_left, punch_right, kick, combo, defend, dodge, roll, hit, hurt_back, defeat |
| Exploration | drive, fly, hover, swim, climb, push, pull, carry |
| Gestes | wave, dance, rap, cheer, clap, point, look, bow, stretch |

## Sauvegarde et limites

Seuls les mouvements choisis sont générés. Pour conserver également des actions importées, cocher la conservation en bas de liste. Une action sélectionnée remplace celle du même nom dans la copie. Décocher les noms à conserver à l’identique. Les réglages de séance sont temporaires. Enregistrer la copie avant de changer de modèle. Les objets tenus, le kart et le terrain ne sont pas inclus dans le fichier.

Le studio attend un bipède debout, tête en haut, bras et jambes dégagés. Un maillage indexé, une primitive triangulée, des textures intégrées PNG ou JPEG ou des couleurs de sommets, GLB autonome de 64 Mio au maximum en lecture et en écriture. Pas de compression Draco, de cibles de morphing ou de squelette arbitraire. Une silhouette incertaine peut nécessiter un ajustement manuel. Les vêtements soudés, les membres très rapprochés et les objets séparés peuvent se déformer.

Si le maillage est lisible mais la pose non reconnue, le studio le montre. Les boutons modifient l’orientation par quarts de tour. **Réessayer** analyse une copie réorientée. **Essayer un squelette assisté** apparaît pour certaines silhouettes plausibles. Vérifier la déformation avant d’enregistrer.

## Contrôles de développement

Dans tools/viewer, lancer `npm ci`, `npm run studio` et `node --test studio.test.mjs`. Comparer les ressources dans app/src/main/assets/studio. Depuis la racine Android, lancer `./gradlew -PofflineSmoke testDebugUnitTest`. Vérifier en mode avion sur appareil réel l’accès aux documents, aux créations et au sélecteur alternatif, la rotation d’écran, la lecture de la liste et la réouverture de la copie exportée.
