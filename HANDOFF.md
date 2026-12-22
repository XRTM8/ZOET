# ZOET Handoff (Current State)

This repository (`ZOET`) holds:
- **Shared native engine:** `rust/otium-core` (`otium-core` v4.0.2, Cinemana API adapter, SSRF/DNS guards, singleflight cache, retry backoff, HLS rewriting, JNI boundary).
- **Android TV client:** `android/` (`applicationId = com.krmzi.app`, Kotlin + Jetpack Compose + Media3/ExoPlayer).

Companion **separate** repositories (keep them separate; do not merge into a monorepo):
- **`ZOETX`** (`e:\PROJECTS\ZOETX`): Android Mobile/Tablet client (`applicationId = com.otium.zoet`, ABIs: `arm64-v8a`, `armeabi-v7a`).
- **`ZOET-Web`** (`e:\PROJECTS\ZOET-Web`): Web/PWA client (`rust/otium-ui` WASM + `web-gateway.js` + `sw.js`).

## Signing & Repository Constraints
- Keep `applicationId = com.krmzi.app` in `ZOET/android/app/build.gradle.kts` and preserve local storage keys.
- Never commit `.signing/`, `android/signing.properties`, private keys, generated `.so` files, `ep.json`, or `home.json`.
- See `SIGNING.md` for local release signing details.

## Recent Verified Changes
1. **`otium-core` (`engine.rs`, `security.rs`, `providers/cinemana.rs`):**
   - Added exponential backoff (up to 2 retries on transient timeout/unavailable/5xx only).
   - Added explicit-allowlist `stale-if-error` (`home:`, `series:`, `movies:`, `search:`, `similar:`). Signed playback links never fall back to stale cache.
   - Added `/api/similar?url=cinemana:<id>` backed by the live-verified Cinemana endpoint `relatedVideos/id/<id>`.
   - Deduplicated and sorted `directStreams` (highest resolution first) and `subtitles` (Arabic first, then English).
2. **`ZOET` & `ZOETX` Android clients:**
   - Added `fetchSimilar` + stream/subtitle deduplication & Arabic-first sorting in `ZoetRepository.kt`.
   - Added optional `textColor` and `backgroundAlpha` parameters to `SubtitleController.configureSubtitleView`.
   - Wired `similar` into `DetailUiState`, `DetailScreen.kt` ("أعمال مشابهة"), and `ZoetAppShell.kt` (`onSelectSimilar`).
   - Wired `prefetchNextEpisode(nextEp.url)` inside `onSavePosition` (triggers during the last 2.5 minutes of playback).
3. **`ZOET-Web`:**
   - Fixed offline asset fallback in `sw.js` with `{ ignoreSearch: true }`.
   - Added `SKIP_WAITING` + guarded one-shot `controllerchange` reload in `web-gateway.js`.

## Verification Split
- **Unit & HTTP tests:** `cargo test --manifest-path rust/otium-core/Cargo.toml --locked` (`14/14` unit + `2/2` HTTP).
- **Static analysis:** `cargo clippy --manifest-path rust/otium-core/Cargo.toml --locked --all-targets -- -D warnings`.
- **Live Cinemana probe:** `latestSeries` succeeded (`id=3161225`); `videoSimilar/id/3161225` returned `404` and was replaced with live-verified `relatedVideos/id/3161225` (returned JSON array of 10 items).
- **Hardware:** No physical Android phone or Android TV device test was performed in this session.
