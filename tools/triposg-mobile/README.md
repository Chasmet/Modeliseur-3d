# Sync SG Max – conversion Android expérimentale

This is a distinct local TripoSG implementation. It does not delegate geometry generation to Stable Fast 3D, TripoSR, a hosted API, or the user's PC.

- Source code revision: a2fce33522cebc080247ad35ab811aeeedc19581
- Official model revision: 2c1c516d22d58db486a058d98d31bb6177344e06
- Weights/code: MIT; DINOv2 and relevant Diffusers components: Apache 2.0. No commercial use of demo RMBG-1.4 or FlashVDM; the Android IS-Net workflow is reused.
- Optional network pack (outside APK): DINO encoder, 21 independent quantized DiT stages, projection layers, two VAE stages. Android follows the official shift-one FlowMatch Euler configuration, and uses 512/1024/2048 latent tokens and 12/24/50 steps; preview quality is intentionally lower than the official 2048-token, 50-step setting.
- Progress is based on actual completed stages and diffusion steps, not elapsed-time simulation. The Android mesh is extracted from the learned SDF. TripoSG is geometry-only: visible photo is projected to UV; hidden surfaces are neutral, not a learned texture.
- Model install is blocked until a build produces an end-to-end CPU qualification manifest. Every downloaded file is checked by SHA-256. CPU desktop qualification does **not** certify speed, quality or stability on an Android phone. Device validation is still required. Existing engines remain available.
- The model pack is planned as an independent GitHub prerelease (not latest), so the application's APK updater is not redirected to model files. Do not publish a pack if any graph or full CPU test fails.
