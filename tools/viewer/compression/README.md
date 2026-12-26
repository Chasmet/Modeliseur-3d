# Atelier Compression — APK personnel

## Parcours

CompressionActivity sert uniquement les assets locaux et les instantanés GLB actifs. Le contrôleur importe et fait valider la source, charge les animations existantes, compresse/restaure une copie puis en compare les données. Le bouton d’export n’est actif qu’après les contrôles de conservation et de lecture. Modifier les réglages invalide le résultat exportable jusqu’à la prochaine compression.

La vue 3D est spécifique à cet atelier. Elle ne s’appuie pas sur le pipeline Motion pour générer, retoucher ou remplacer les animations.

## Contrôles

- audit.js : validateur Khronos sur les données logiques décompressées ; inventaire, références, instants ; comparaison exhaustive des bufferViews et de la structure JSON hors stockage physique. Absence initiale = non applicable, pas « conservé » fictif.
- preview.js : Three.js et décodeur Meshopt, animations liées à leurs cibles, valeurs de toutes les clés finies, poses testées à 12 instants maximum par clip et 32 sommets maximum par maillage. Les deux vues partagent l’horloge et la caméra. Ces échantillons ne certifient pas visuellement toutes les images.
- worker.js : le codec et la validation s’exécutent à l’écart du thread de l’interface. Les données privées de l’audit ne sont pas copiées vers l’interface.
- Android : fermeture du document écrit, relecture par ContentResolver dans un nouvel instantané et comparaison du SHA-256 et de la longueur avant compressionSaved. reopenSaved relit à nouveau l’URI réelle et refuse un document modifié. Une erreur d’export utilise compressionExportError et retire la validation.

L’original n’est jamais ouvert pour écriture. La destination exacte de l’original est refusée. Les fichiers inconnus ou les ressources externes ne sont pas chargés. Les images ne sont pas recompressées. L’aperçu refuse les images hors budget avant décodage ; il n’en réduit jamais la définition.

## Vérification reproductible

Depuis tools/viewer :

```sh
npm ci --ignore-scripts
node --test
npm run build
node build-studio.mjs
npx playwright install --with-deps chromium
node qa/compression-browser.mjs
```

Le test navigateur utilise les bundles réels et leur CSP, avec un pont Android simulé. Il ne prouve pas une exécution sur le téléphone. Les tests Android et la publication signée sont exécutés dans GitHub Actions. La version installée et les essais sur appareil doivent toujours être rapportés séparément.

## Limites

GLB autonome jusqu’à 64 Mio, extensions acceptées par le codec local. Un codec inconnu, une image indécodable ou un aperçu indisponible ne reçoit pas de feu vert artificiel. Khronos ne couvre pas entièrement toutes les extensions : les avertissements sont conservés. Une texture dominée par des données déjà compressées peut empêcher tout gain. Le mode Maximum essaie les niveaux d’encodage exacts disponibles sans quantification et conserve le plus petit résultat.

La référence de l’export est limitée à la session de l’activité. Après fermeture complète, réimporter le GLB enregistré permet de le tester de nouveau.
