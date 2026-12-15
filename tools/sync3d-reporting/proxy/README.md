# Proxy TLS isolé — candidat local, non déployé

Ce répertoire fournit une configuration Nginx autonome réservée au récepteur de signalements **Sync3D Google Play**. Aucun fichier ne touche le service partagé, le MCP personnel, un autre projet, ni la base de production.

`nginx_proxy.py` produit un fichier **privé 0600** dans un répertoire 0700, ne réécrit pas une configuration existante, n'imprime jamais le secret et écoute seulement sur 127.0.0.1 avec TLS. Fournir certificat et clé valides et le secret proxy ASCII aléatoire indépendant `SYNC3D_REPORT_PROXY_SECRET` via coffre, jamais en ligne de commande. Le récepteur doit tourner en mode `--behind-proxy`, dans le même environnement isolé, avec son autre secret de quota. Lancer Nginx avec un superviseur dédié et privilèges minimaux. Ne jamais utiliser `nginx -T`, publier la config ou inclure le répertoire privé dans Git/artifacts.

- POST uniquement sur /v1/sync3d/reports ; tous autres endpoints fermés, réponse 405 pour méthode non autorisée, limite 4 Kio, limitation de débit et de connexions.
- Le proxy remplace systématiquement les deux en-têtes authentifiés et retire les en-têtes de provenance arbitraires. Le client IP est le pair réel **de Nginx**, pas une valeur forgée. Ne pas déployer derrière un autre intermédiaire sans vérifier et configurer explicitement la chaîne de confiance.
- Pas de log d'accès ; erreurs critiques éventuelles dans un fichier privé, à auditer et encadrer (cela ne garantit pas l'absence de métadonnées réseau dans tout l'environnement). Certificat et clé test jetables uniquement lors de l'intégration CI.
- Toute ouverture réelle à Internet, DNS, certificat public, persistance, sauvegarde/restauration, supervision, choix des opérateurs et rétention restent à autoriser, configurer et tester. Ce candidat loopback ne suffit pas pour activer le client Android ni pour une attestation Google Play. Ne pas lever le verrou release.

## Recette réelle en CI

`python3 tools/sync3d-reporting/proxy/test_nginx_proxy.py` nécessite nginx et openssl. Le test démarre réellement Nginx en TLS, le récepteur Python en mode proxy et SQLite dans un répertoire temporaire, utilise des ports élevés locaux, génère des secrets jetables, fait des requêtes HTTPS réelles, vérifie le rejet d'un certificat non approuvé, la substitution des en-têtes forgés/dupliqués, les routes fermées et taille limite, le reçu idempotent et le conflit, la boîte privée conservée après redémarrage, la revue et l'escalade/opérateur CLI, et refuse la réécriture automatique. Aucun achat ni Android public ni signalement d'utilisateur.
