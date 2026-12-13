# Animation GLB · 6.15.0 (78)

## Deux boutons pour les coups

- Sur la manette à pied, touche **Poing** ou **Pied** une fois pour jouer un coup. Maintiens le bouton pour enchaîner. La lettre surlignée indique le prochain côté du personnage.
- Dans **Coups**, choisis séparément le côté des poings et celui des pieds. Gauche seule, droite seule, alternance gauche-droite ou variantes avec des doubles.
- Pour choisir l’ordre exact, ouvre **Composer ma série** et ajoute de 2 à 8 coups. Valide avec **Appliquer**.
- Le studio propose 50 actions. Le pack **Séries de coups** permet d’exporter uniquement les deux enchaînements. Chaque série exportée retrouve son ordre quand tu rouvres ce GLB dans le studio.

Les réglages et la génération d’animation restent locaux. Installe la mise à jour par-dessus la version précédente pour conserver les données.

## Règles des mouvements

Les commandes tactiles Poing et Pied (X et B au clavier) ont un curseur indépendant. Le réglage initial de chacun est GDGD, du point de vue du personnage. Changer les deux réglages puis appliquer repart au premier geste. Annuler préserve les positions. Un toucher bref joue un seul segment de la série. Un appui prolongé répète le cycle et le relâchement laisse finir le geste. Si les deux commandes sont maintenues, le contrôleur alterne les deux types. Quatre pressions rapides peuvent attendre le geste en cours. Les interruptions et les changements de mode libèrent les pressions.

Le mode Varié commence par GDDGDG. Autre variante change la proposition. Les propositions évitent trois gestes consécutifs du même côté, y compris au retour en début de boucle. Une série manuelle accepte les répétitions libres. Chaque côté est calculé dans le repère du modèle.

## Compatibilité

Le nom historique kick représente le pied droit. kick_left représente le pied gauche. punch_left et punch_right restent les clips de poings unitaires. Les séries se nomment combo et kick_combo. Les pistes glTF standard contiennent les poses et les durées. Le champ facultatif animation.extras.sync30Pattern mémorise uniquement l’ordre G/D, pour les séries effectivement exportées. Sans cette information valide, le studio propose GDGD. Un autre logiciel peut retirer ce champ tout en conservant les animations.

Le réglage Coups ne modifie pas les cases cochées. Après une modification, exporter les séries souhaitées pour enregistrer l’ordre. Le bouton Manuel continue de gérer la vitesse de chaque animation. Les limites d’import et de squelette de la version 6.14 s’appliquent.

## Vérification

Depuis tools/viewer, exécuter npm ci --ignore-scripts puis npm run studio. Les tests parcourent les 50 actions du robot, les intervalles utilisés par la manette, les variantes, le réimport, la conservation des autres clips et les fichiers invalides. Une construction Android complète exécute la génération du studio avant l’empaquetage. Les trois fichiers générés pour WebView ne sont plus suivis dans Git.

Sur appareil, tester un GLB personnel, Poings sur Gauche seule et Pieds sur Varié. Alterner les commandes, les maintenir et relâcher. Vérifier les gestes, le retour Android dans Coups et les autres modes. Réimporter le GLB généré avec les deux séries et comparer leur ordre. Le résultat visuel dépend du squelette et de la pose source.
