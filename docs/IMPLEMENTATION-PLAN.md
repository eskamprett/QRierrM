# QRierrM implementation plan

## Experience modes

| Capability | Simple | Complete | Extended |
|---|---:|---:|---:|
| One compact app surface | Yes | Optional | Optional |
| Tile orientation and shape | Implemented foundation | — | Advanced |
| Home pages and app drawer | — | Planned | Planned |
| Grid/list app presentation | — | Foundation | Foundation |
| Application search | Foundation | Foundation | Foundation |
| Android widgets | — | Planned | Planned |
| Custom app artwork | — | — | Planned |
| Image-library widget | — | — | Planned |
| Advanced borders, outlines and colors | Shared settings planned | Shared settings planned | Extended controls planned |

## Shared visual system

- Accent: `#A47449`.
- Dark and light appearance.
- Real installed-app icons are displayed in the current app surfaces.
- Live name filtering is available through the launcher search field.
- Per-icon border, outline color, shape and size remain planned shared launcher settings.
- Long-press the workspace to open launcher actions and settings.

## Implementation status and sequence

1. **Foundation — committed:** Android project, first-run mode choice, mode persistence and basic app discovery.
2. **App presentation — committed, build-unverified:** real installed-app icons, live app-name search, Simple Mode orientation/shape and A–Z/Z–A ordering, plus Complete/Extended grid/list scaffolding.
3. **Complete Mode — planned:** editable home pages, app drawer behavior, Android `AppWidgetHost` integration, widget configuration and resize.
4. **Extended Mode — planned:** custom image assets, app-icon overrides and image-library widget. PNG is first; GIF depends on Android API support; SVG requires a small renderer or carefully selected parser.
5. **Shared visual customization — planned:** border editor, hue/HEX color picker, icon shapes, themes and gesture settings.
6. **App utilities — planned:** app-lock UX and credential storage; freezer feasibility and user-consent design; app-manager deep links.
7. **Release hardening — pending:** accessibility, performance, security, device tests and release-size measurements.

## Android platform boundaries

A normal third-party launcher cannot silently clear another app's data/cache, force-stop arbitrary packages, or freeze apps in the same way as a privileged system app/device owner. QRierrM must use supported system settings/intents or an explicitly provisioned device-owner path; it must not promise privileged controls it does not have. Launcher-level app lock is an access gate inside QRierrM, not a substitute for Android sandbox/security controls.

## Release-size gate

The <5 MB APK goal is not verified yet. Measure the minified release APK after each major feature. Prefer platform APIs, avoid bundled icon packs/fonts, and keep optional decoders modular. Do not mark the target achieved until the actual artifact size is recorded.

## Verification

The current repository scaffold and latest UI changes have not yet been compiled, instrumented or tested on a physical Android device. Do not treat committed source as a verified APK.
