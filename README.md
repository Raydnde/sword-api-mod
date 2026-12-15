# Sword API client (example mod)

Fabric mod for Minecraft **1.21.11** that lets the raydn sword bot (`wss://api.raydn.de/v1/sword`) fight for you.
Needs Fabric Loader 0.17+ and Fabric API.

1. Put `build/libs/sword-api-mod-1.0.1.jar (or the release)` and Fabric API in `mods/`, start the game once.
2. Put your key in `config/swordapi.json`:
   ```json
   { "apiKey": "sk_...", "url": "wss://api.raydn.de/v1/sword", "range": 32, "memory": "auto",
     "autoRespawn": true, "selectSword": true, "waitMs": 30 }
   ```
3. Press **K** (Controls: "Sword bot on/off"). A round is the nearest other player within `range` while both are
   alive; the bot plays until one dies or the opponent leaves. K again stops it.

While the bot fights, your mouse and fight keys (movement, jump, sneak, sprint, attack, use, hotbar, swap, drop,
inventory) are off, so they can't fight its inputs. It keeps fighting with chat or the pause menu open, and losing
window focus doesn't pause it. Toggle sprint/sneak are fine.

Messages from the API (connected, quota left, errors) show in chat as `[Sword API]`.
`memory`: `auto` = the bot remembers each opponent for up to 8 rounds, `wipe` = every round fresh.
Best results with the kit it was trained on: full diamond armor Protection III, diamond sword without Sharpness.

Build: `./gradlew build`

## License

MIT, see `LICENSE`. Copyright (c) 2026 jo29_29.

## Verified builds

Release jars are built by GitHub Actions from this repository's source (`.github/workflows/release.yml`) and come
with a build-provenance attestation signed through GitHub (Sigstore). To check that a jar was built here, from the
tagged commit and not changed since:
```
gh attestation verify sword-api-mod-1.0.1.jar -R Raydnde/sword-api-mod
```
