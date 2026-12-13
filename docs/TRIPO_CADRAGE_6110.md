# Cadrage et finition TripoSR · 6.11.0

## Éditeur

Le rectangle est exprimé dans les coordonnées normalisées de la photo détourée. Le zoom et le déplacement de la vue ne modifient ni les coordonnées ni le fichier d’origine. Un cadre déjà enregistré pour la même image garde la priorité. Sinon, le détecteur Android peut proposer un cadre de départ. Le réglage manuel reste possible en cas d’échec.

L’éditeur plein écran utilise la même image pour la vue, la loupe et la vérification locale. La loupe grossit le point de contact par deux. Les huit zones de redimensionnement emploient des déplacements relatifs. Une marge permet de déplacer le bord supérieur, même à la première ligne de pixels. Les commandes passent sur le côté en paysage pour les écrans suffisamment larges.

**Repères** lance le détecteur local en tâche de fond. Onze points sont affichés parmi les 468 pour laisser les traits visibles. Changer le cadre efface la prévisualisation. Un résultat tardif pour un ancien cadre est ignoré. La vérification ne lance aucune génération et ne garantit pas que le maillage acceptera le relief. Le mode **Autre détail** reste disponible.

## Géométrie

Après un échec des cadrages habituels, le détecteur teste des fenêtres plus resserrées et légèrement décalées. Un filtre réduit le crénelage à l’entrée du détecteur uniquement. Les deux tailles doivent donner des repères cohérents. Une détection de secours ne suffit pas à estimer le crâne.

Le lissage atténue les marches près des arêtes tout en limitant le déplacement de leurs voisins. Un pli serré peut être séparé localement le long des normales. La correction est contrôlée sur le maillage soudé avant séparation des coordonnées de texture. Le gros plan est comparé aux positions après subdivision, avec des indices identiques. La tête est vérifiée séparément par rapport au visage déjà validé. Un profil non validé ne remplace jamais ce visage.

Le comptage couvre les franchissements francs arête-face. Le temps et la mémoire de calcul sont bornés. Les contacts tangents, les chevauchements coplanaires et l’aptitude à l’impression 3D restent à examiner séparément. La reconstruction à une photo ne peut pas mesurer les surfaces invisibles.

## Recette

- Lancer les tests Java et Android simulé avec `./gradlew -PofflineSmoke testDebugUnitTest`. Les jeux d’essai privés facultatifs sont fournis localement et restent hors du dépôt.
- Tourner l’écran, pincer, déplacer le cadre jusqu’aux limites, annuler, rouvrir le projet et confirmer le mode choisi. Tester une image sans visage et une photo frontale en mode avion.
- Vérifier les exports avec et sans correction du crâne. Conserver les indices, les textures des anciens GLB sans recalage et les anciens projets.
- Mettre à jour depuis la version 73 avec la signature personnelle GitHub. Vérifier la réouverture, la mémoire et la chauffe sur appareil réel.
