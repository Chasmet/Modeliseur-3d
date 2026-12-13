# Studio local 6.16.0 · Profils et manette

Version Android personnelle 79, package `com.chasmet.modeliseur3d`. La sélection d’un profil adapte les clips, la prévisualisation et la manette. L’éditeur utilise le même moteur de calcul pour l’aperçu et le GLB enregistré.

## Essai rapide

1. Dans **Animation GLB**, ouvrir la liste en haut à gauche. Les modèles d’essai incluent un robot, un primate, un golem, un renard, un fauve, un oiseau et un dragon.
2. Choisir **Importer du téléphone**. Sur un maillage statique, vérifier le profil proposé, mettre le corps debout de face, puis toucher **Animer ce modèle**. Les rotations sont appliquées à une copie.
3. Vérifier la marche et la nage. Tester le vol si le modèle possède des ailes. Avec **Manuel**, régler la vitesse ou la position des articulations estimées. Avec **Packs**, choisir un ensemble d’actions.
4. Générer une copie et la rouvrir dans le studio. Les pistes de mouvement sont des animations glTF ordinaires. L’information facultative `asset.extras.sync30Profile` restitue le profil lorsque les articulations correspondent.
5. Pour changer le type d’une copie avec un squelette incompatible, lire le message et confirmer le nouveau squelette. Les animations liées à l’ancien squelette restent dans le fichier original.

## Profils

| Identifiant | Modèle | Clips | Particularité |
| --- | --- | ---: | --- |
| human | Humain | 55 | Bipède debout |
| ape | Singe | 55 | Appuis et balancement des bras du primate bipède |
| humanoid | Humanoïde | 55 | Démarche plus lourde |
| quad | Animal à quatre pattes | 20 | Allures et queue articulée |
| beast | Créature à quatre pattes | 20 | Rythme et amplitude de la créature |
| bird | Animal ailé | 23 | Deux pattes et deux ailes |
| dragon | Dragon | 25 | Quatre pattes et deux ailes |

## Contrôles

Les flèches dédiées entourent Esquive. Au clavier, maintenir la direction et presser V. Le déplacement latéral tient compte de la caméra. Dans le GLB, les esquives gauche et droite expriment les côtés du corps, avec reprise d’appui sur place. La manette applique la translation dans le monde du jeu.

La brasse et le crawl sont sélectionnables sur les bipèdes. Le contrôleur change de nage selon la profondeur et le déplacement. Le sillage, la caméra, le décor et les commandes sont propres au terrain d’essai.

## Domaine pris en charge

GLB 2.0 local de 64 Mio maximum, maillage triangulé indexé unique, matériaux et images intégrés. Les GLB compressés, multimaillages ou comportant des dépendances externes ne sont pas pris en charge. La pose initiale doit être identifiable. Le haut du modèle correspond à +Y et l’avant à +Z. Un nom de fichier peut suggérer une famille. Le type choisi par la personne reste prioritaire sur un maillage statique.

Le squelette animal estime le tronc, les articulations des pattes, le cou et la queue. Les ailes comportent deux segments de chaque côté. Les pièces soudées, membres confondus, longues capes et ailes repliées réduisent la fiabilité des poids. Préférer une pose neutre. Le singe utilise une anatomie bipède, le dragon une anatomie à six membres. Les rigs d’autres logiciels peuvent demander un nouveau calcul sur une copie.

## Vérification

Depuis tools/viewer, exécuter `npm ci --ignore-scripts` puis `npm run studio`. Les tests couvrent les sept profils, la lecture Three.js, les boucles, les esquives, les packs, les combinaisons manuelles et la conservation des maillages. Le test Android complémentaire vérifie la présence des commandes et des identifiants de clips dans les ressources WebView.

Sur appareil, vérifier l’import local, l’orientation, l’appui simultané joystick et Esquive, le changement de caméra, le retour arrière, le passage crawl-brasse, la plongée, le vol, l’export et la réouverture d’une copie.
