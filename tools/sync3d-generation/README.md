# Test réel de génération locale Sync Photo

Lance un APK public debug x86_64 sur un émulateur CI Android 35 jetable, hors connexion (radios désactivées et vérifiées, application sans INTERNET). Sélectionne une image de vase synthétique bénigne via le **vrai** sélecteur Android, demande la qualité Aperçu et déclenche réellement le calcul TripoSR. Aucun faux résultat, pas de mock, pas de poids de modération ni accès Play.

Vérifie que la génération a réellement enregistré un nouveau GLB local (en-tête GLB, chunks JSON/BIN, triangles et texture, provenance locale TripoSR une image), extrait l'original du stockage privé du seul APK debug via `run-as`, puis ouvre le GLB dans la visionneuse réelle. Trois PNG bruts si toutes les étapes réussissent ; ne pas accepter la capture d'entrée ou un diagnostic comme preuve de génération. Le résultat ne mesure pas la qualité de reconstruction ni les performances du téléphone ARM, ne valide ni Fusion, ni achats, ni modération, ni le bundle signé.

Le workflow est distinct des 7 captures déjà réussies et de la release personnelle. Si le test échoue, conserver le motif et les preuves, ne jamais annoncer un succès. La fixture est uniquement une image d'essai synthétique générée par code, pas une capture générée ni une photo personnelle. 
