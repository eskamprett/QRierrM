# QRierrM implementation plan

## Experience modes

| Capability | Simple | Complete | Extended |
|---|---:|---:|---:|
| Compact single app surface | Implemented foundation | Optional | Optional |
| Tile orientation and shape | Implemented foundation | — | Planned advanced |
| Installed app icons and search | Implemented foundation | Implemented foundation | Implemented foundation |
| Grid/list app presentation | — | Implemented foundation | Implemented foundation |
| Home pages and editable workspace | — | Planned | Planned |
| Android widgets | — | Basic host/picker/restore foundation | Basic host/picker/restore foundation |
| Custom PNG/GIF/JPEG app icons | — | — | Basic per-app URI override |
| SVG app artwork and image-library widget | — | — | Planned |
| Image-library widget | — | — | Planned |
| Icon border visibility/shape/HEX color | Implemented foundation | Implemented foundation | Implemented foundation |

## Shared visual system

- Accent: `#A47449`.
- Dark and light appearance.
- Real installed-app icons and live app-name filtering.
- Configurable icon border visibility, border shape and HEX color.
- Per-app launcher PIN gate using a salted PBKDF2-HMAC-SHA256 hash.
- Long-press app actions and workspace launcher actions.

## Implementation status and sequence

1. **Foundation — committed:** Android project, first-run mode choice, mode persistence and installed-app discovery.
2. **App presentation — committed, build-unverified:** real icons, live search, Simple Mode orientation/shape and A–Z/Z–A ordering, Complete/Extended grid/list scaffolding.
3. **Visual customization — partial:** icon border toggle, rounded/circle/square shape and HEX border color committed; hue picker and advanced editor remain.
4. **App utilities — partial:** PIN-gated app launch, authenticated unlock, Android App Info/storage deep link, user-confirmed uninstall intent and launcher-only hide/restore committed. Cache clearing and force-stop remain system-controlled.
5. **Complete Mode — partial:** basic `AppWidgetHost`, system widget picker, provider configuration launch and widget ID restore are committed. Editable multi-page workspace, widget resize/removal and polished layout remain.
6. **Extended Mode — planned:** custom image assets, SVG rendering and image-library widget. PNG/GIF/JPEG URI overrides are implemented at a basic level; GIF animation, SVG decoding and library widget remain.
7. **Release hardening — pending:** accessibility, performance, security review, automated tests, device tests and release-size measurements.

## Android platform boundaries

A normal third-party launcher cannot silently clear another app's data/cache, force-stop arbitrary packages, or freeze apps like a privileged system app/device owner. QRierrM must use supported Android settings/intents or an explicitly provisioned device-owner path; it must not promise privileged controls it does not have. Launcher-level App Lock only gates launches initiated through QRierrM and is not a substitute for Android's OS-level security.

## Release-size gate

The <5 MB APK goal is not verified yet. Measure the minified release APK after each major feature. Prefer platform APIs, avoid bundled icon packs/fonts, and keep optional decoders modular. Do not mark the target achieved until the actual artifact size is recorded.

## Verification

The current source changes have been committed, but the project has not yet been compiled, instrumented or tested on a physical Android device. Do not treat committed source as a verified APK.
