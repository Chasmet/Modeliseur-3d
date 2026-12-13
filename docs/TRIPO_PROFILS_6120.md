# Côtés et dos · TripoSR 6.12.0

Dans le mode à une photo, la préférence existante du crâne active le traitement des côtés et du dos avec le relief du visage. La retouche d’un GLB d’origine dispose d’une case distincte, activée à l’ouverture. L’ancienne surcharge Java de retouche conserve le réglage sans traitement des profils. Le mode quatre vues et les données de galerie restent séparés.

## Géométrie

La correction distingue l’enveloppe du crâne et les deux oreilles. Une déformation locale trop importante réduit le gain de la région concernée. Le contrôle final compare la proposition au visage validé et vérifie les traversées arête-face, les inversions et les longueurs des arêtes. Un échec conserve la forme mesurée. Il n’empêche plus la correction des couleurs lorsqu’un repère 3D fiable est disponible.

Pour retoucher une tête existante, la méthode exige une détection enregistrée dans le GLB original, une nouvelle détection dans la septième tuile, des yeux alignés et un volume cohérent de chaque côté. Le rapport largeur/hauteur est déduit des coordonnées UV et des sommets. La détection seule d’un ancien dessin ne justifie pas une nouvelle forme du crâne.

## Textures

Le moteur échantillonne les tempes, les joues et le sommet du front. La correction suit la même position 3D sur les différentes tuiles. La retouche calcule ces positions avant de déplacer les sommets du modèle texturé. Le traitement de matière transfère de petites variations de luminosité, sans recopier une partie complète de la photo. Il ignore la tête et la vue de face. Le raccord final recherche les bords qui possèdent les mêmes sommets 3D de part et d’autre de deux tuiles. Il modifie une bande de 2,5 pixels sur les tuiles secondaires uniquement.

Dans les métadonnées GLB, headCompletionUsed, headColorUsed, hiddenMaterialUsed et seamsAdjusted distinguent la forme, la teinte, les matières et les raccords. Une retouche enregistre aussi profileShapeUsed, profileRepairPixels, hiddenMaterialPixels et seamPixels. Les valeurs sont des compteurs de traitement, pas des notes de fidélité.

## Contrôle

Exécuter les tests avec `./gradlew -PofflineSmoke testDebugUnitTest`. Vérifier une vue de face, les deux profils, les deux vues arrière obliques et le dos. Examiner les couleurs et la géométrie sans texture. Comparer les arêtes communes par échantillonnage bilinéaire à position 3D identique. Un écart moindre indique un raccord plus régulier. Il ne garantit pas la fidélité des parties cachées.

Sur appareil, essayer un modèle avec et sans visage, un modèle sans gros plan et un modèle déjà retouché. Vérifier la réouverture de la copie et de son original. Les contacts coplanaires et la compatibilité avec une impression 3D restent hors de ce contrôle.
