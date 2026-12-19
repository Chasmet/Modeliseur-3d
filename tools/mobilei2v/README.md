# Reconstruction des graphes de scène
Conversion Android de MobileI2V (HUST Vision Lab, Apache-2.0) et du VAE LTX-Video (Lightricks, licence du modèle sur Hugging Face). Les poids restent dans les fichiers fournis par les éditeurs. Aucun exécutable téléchargé ni désérialisation Python sur Android. L’application lit les tenseurs par position et vérifie les deux fichiers avant installation. Changer de révision exige de reconstruire les trois graphes.

Utiliser Linux x86_64 et Python 3.12 depuis un dossier de travail vide avec les trois scripts. Installer torch 2.8.0 CPU, diffusers 0.35.2, numpy 1.26.4, onnx 1.17.0, transformers 4.55.4, accelerate 1.10.1 et leurs dépendances. Mettre la racine du dépôt https://github.com/hustvl/MobileI2V au commit 0063740743d06a60796242e650d7df8ba0a1b920 dans PYTHONPATH pour RotaryEmbedding3D.

Reprendre les URL épinglées et les SHA-256 de MobileScene.java. Enregistrer hybrid_371.pth sous weights.pth et le fichier de Lightricks dans vae/diffusion_pytorch_model.safetensors. Récupérer vae/config.json à la même révision LTX (SHA-256 e8f12ad5305b1508f6e456797d48ab8e9fdd091c686ccf814a293ee96ce89dbb). Vérifier les trois empreintes avant conversion.

```sh
python export.py motion
python export.py vae
python fix.py
for file in *.onnx; do gzip -9nc "$file" > "$file.pack"; done
```

Placer les trois graphes compressés sous app/src/main/assets/mobilei2v. Le port conserve la première tranche latente et applique 30 pas Euler avec décalage 3. Le format carré impose une grille 12 × 12. La moyenne du VAE remplace le tirage aléatoire du portrait initial. Les blocs hybrides du fichier fourni ne consomment pas de conditionnement textuel. Le mouvement reste aléatoire. La sortie native est de 17 images 384 × 384. Vérifier sur Android sans réseau après installation des poids, y compris le MP4 et la suppression du modèle.
