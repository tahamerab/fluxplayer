# FluxPlayer

FOSS, offline-first Android media player built on **libmpv** — no ads, no analytics, no telemetry.

- Kotlin + Jetpack Compose + Material 3 (true AMOLED pitch-black theme)
- Playback engine: `io.github.midasvo:libmpv` (prebuilt AAR from Maven Central — mpv + FFmpeg + libplacebo, no native compilation)
- applicationId: `io.github.tahamerab.fluxplayer`

## Download
Installable signed APKs are published on the [Releases](../../releases) page
(`FluxPlayer-arm64-v8a.apk` for modern phones, `FluxPlayer-universal.apk` for everything else).

## Roadmap
Phase 1 — skeleton + verified CI release pipeline · Phase 2 — core engine & gesture player ·
Phase 3 — library, Room, PiP & background audio · Phase 4 — subtitle suite & audio DSP ·
Phase 5 — trim, screenshots, shaders, network streams, vault · Phase 6 — QA & v1.0.0
