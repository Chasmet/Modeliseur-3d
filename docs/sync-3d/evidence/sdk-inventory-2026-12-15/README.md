# Inventaire effectif SDK public — preuve brute du 15 décembre 2026

Original de l'artifact 16843305712 (exécution [49460712790](https://github.com/Chasmet/Modeliseur-3d/actions/runs/49460712790), deuxième tentative réussie après HTTP 429). Source `3ed73daa8ab8e6126c7d9103e929cee301834b8d`. 60 modules, 61 artefacts réellement résolus et hachés, graphes debug/release identiques, arêtes, manifests AAR avant fusion, scan nominal des 150 fichiers Java publics. Les deux fichiers JSON sont les originaux extraits, pas une reconstruction du résultat.

- `android-runtime.json` SHA256 `1e538564a94044e61eed19489cc31ee84762414420b0a0718c641754755d6b26`.
- `summary.json` SHA256 `95eba357aee2b276b822d8470e40083abb4e7372806282bbc71ea1cdf3ae7fff`.

Cette preuve établit les SDK/artefacts et surtout les dépendances transitives de Google Play Billing vers DataTransport et Location ; elle n'établit pas de collecte de position, de télémétrie effective, ni d'absence de collecte. Le manifeste public debug récent réel retire INTERNET et ACCESS_NETWORK_STATE ; avant activation réseau pour signalements, vérifier SDK/IPC et flux effectifs. Aucun APK/AAB signé, donnée utilisateur, identifiant matériel, secret ou autre application dans l'inventaire. Aucune déclaration Google Play automatiquement validée.
