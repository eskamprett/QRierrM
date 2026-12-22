# QRierrM implementation plan

## Experience modes

| Capability | Simple | Complete | Extended |
|---|---:|---:|---:|
| One compact app surface | Yes | Optional | Optional |
| Tile orientation and shape | Yes | — | Advanced |
| Home pages and app drawer | — | Yes | Yes |
| Grid/list app presentation | — | Yes | Yes |
| Android widgets | — | Yes | Yes |
| Custom app artwork | — | — | Planned |
| Image-library widget | — | — | Planned |
| Advanced borders, outlines and colors | Shared settings | Shared settings | Extended controls |

## Shared visual system

- Accent: `#A47449`.
- Dark and light appearance.
- Per-icon border, outline color, shape and size are shared launcher settings.
- Long-press the workspace to open launcher actions and settings.

## Planned implementation sequence

1. Android project, first-run mode choice, mode persistence and basic app discovery.
2. Real app icons, configurable Simple Mode tile layout, and app sorting options.
3. Complete Mode home pages, app drawer, Android `AppWidgetHost` integration and widget resize/configuration.
4. Extended Mode custom image assets, app-icon overrides and image-library widget. PNG is first; GIF depends on Android API support; SVG requires a small renderer or carefully selected parser.
5. Shared border editor, hue/HEX color picker, icon shapes, themes and gesture settings.
6. App-lock UX and credential storage; freezer feasibility and user-consent design; app-manager deep links.
7. Accessibility, performance, security, device tests and release-size measurements.

## Android platform boundaries

A normal third-party launcher cannot silently clear another app's data/cache, force-stop arbitrary packages, or freeze apps in the same way as a privileged system app/device owner. QRierrM must use supported system settings/intents or an explicitly provisioned device-owner path; it must not promise privileged controls it does not have. Launcher-level app lock is an access gate inside QRierrM, not a substitute for Android sandbox/security controls.

## Release-size gate

The <5 MB APK goal is not verified yet. Measure the minified release APK after each major feature. Prefer platform APIs, avoid bundled icon packs/fonts, and keep optional decoders modular. Do not mark the target achieved until the actual artifact size is recorded.