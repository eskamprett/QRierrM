# QRierrM implementation plan

## Experience modes

| Capability | Simple | Complete | Extended |
|---|---:|---:|---:|
| Compact single app surface | Implemented foundation | Optional | Optional |
| Tile orientation and shape | Implemented foundation | — | Planned advanced |
| Installed app icons and search | Implemented foundation | Implemented foundation | Implemented foundation |
| Grid/list app presentation | — | Implemented foundation | Implemented foundation |
| Home pages and editable workspace | — | Three fixed pages with persisted app shortcuts; management incomplete | Three fixed pages with persisted app shortcuts; management incomplete |
| Android widgets | — | Host/picker/configure/restore, resize and remove foundations | Host/picker/configure/restore, resize and remove foundations |
| Custom PNG/GIF/JPEG/SVG app icons | — | — | Theme Editor asset mapping foundation |
| Theme archive import/export | — | — | Versioned ZIP manifest, media validation and settings application foundation; exports routed to QRierr Documents/QRierrM/Themes |
| Theme library and theme switching | — | — | Imported themes can be reapplied; rename/delete/default reset remain |
| Icon border visibility/shape/HEX color | Implemented foundation | Implemented foundation | Implemented foundation |

## Shared visual system

- Accent: `#A47449`.
- Dark and light appearance.
- Real installed-app icons and live app-name filtering.
- Configurable icon border visibility, border shape and HEX color.
- Per-app launcher PIN gate using a salted PBKDF2-HMAC-SHA256 hash.
- Long-press app actions and workspace launcher actions.

## Implementation status and sequence

1. **Foundation — committed:** Android project, first-run mode choice, mode persistence and installed-app discovery. Mode selection now presents all three options horizontally with responsive equal-width cards and a separate centered confirmation action; first-run completion offers the Android default-Home role request, and Settings can reopen Android Home settings to change the default.
2. **App presentation — committed, build-unverified:** real icons, live search, Simple Mode orientation/shape and A–Z/Z–A ordering, Complete/Extended grid/list scaffolding.
3. **Visual customization — partial:** icon border toggle, rounded/circle/square shape and HEX border color committed; hue picker and advanced editor remain.
4. **App utilities — partial:** PIN-gated app launch, authenticated unlock, Android App Info/storage deep link, user-confirmed uninstall intent and launcher-only hide/restore committed. Cache clearing and force-stop remain system-controlled.
5. **Complete Mode — partial:** Home has three horizontally paged shortcut surfaces with persisted app pins; app drawer has search, grid/list and sorting; widget host supports picker/configuration/restore and basic resize/remove actions. Page management, true drag-to-place, and a full-screen drawer remain.
6. **Extended Mode — partial:** Theme Manager exports/imports named versioned `.qrierrm.theme` archives with JSON settings, icon mappings and validated PNG/JPG/JPEG/GIF/SVG assets. Imported themes can be selected and reapplied; Theme Editor selects per-app artwork only in Extended Mode. Theme rename/delete and complete restoration of every future theme property remain; wallpaper packaging and default-theme reset are implemented foundations.
7. **Release hardening — pending:** accessibility, performance, lifecycle, PIN abuse protection review, automated tests, device tests and release-size measurements.

## Shared storage and diagnostics

- User-selected `QRierr Documents` directory is persisted through Android Storage Access Framework.
- Theme archives export to `QRierr Documents/QRierrM/Themes`.
- Uncaught crash reports are buffered privately and copied to `QRierr Documents/QRierrM/.Logs` once the folder grant exists. `.Logs` is dot-prefixed and hidden by file managers that honor hidden-directory conventions.
- Application ID: `app.qrierrapps.m` (Gradle namespace remains `app.qrierr.launcher` for the existing Java source package).

## Android platform boundaries

A normal third-party launcher cannot silently clear another app's data/cache, force-stop arbitrary packages, or freeze apps like a privileged system app/device owner. QRierrM must use supported Android settings/intents or an explicitly provisioned device-owner path; it must not promise privileged controls it does not have. Launcher-level App Lock only gates launches initiated through QRierrM and is not a substitute for Android's OS-level security.

## Release-size gate

The <5 MB APK goal is not verified yet. Measure the minified release APK after each major feature. Prefer platform APIs, avoid bundled icon packs/fonts, and keep optional decoders modular. Do not mark the target achieved until the actual artifact size is recorded.

## Verification

The current source changes have been committed, but the project has not yet been compiled, instrumented or tested on a physical Android device. Do not treat committed source as a verified APK.
