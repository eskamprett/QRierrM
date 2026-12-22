# QRierrM

A lightweight Android launcher project built around three selectable experiences:

- **Simple Mode** — a compact single-surface app launcher with configurable tile shape, orientation and alphabetical ordering.
- **Complete Mode** — the planned conventional launcher experience with home pages, app drawer, grid/list layouts and Android widgets.
- **Extended Mode** — the planned customization-focused experience with custom app artwork and an image-library widget.

## Product constraints

- Native Android implementation (Java + Android Views), with no mandatory third-party runtime libraries.
- Target APK size: **under 5 MB**. This is a release-build goal and has not yet been measured.
- Accent color: `#A47449`; dark and light themes.
- Long-press the workspace to open launcher actions and settings.
- App lock, freezer and app management must respect Android platform restrictions and user consent.

## Current foundation

- Android HOME activity and first-run selection among the three modes.
- Persistent mode, theme, tile orientation/shape, presentation and sorting preferences.
- Basic installed-launcher-app discovery and launch.
- Basic Simple Mode tiles and Complete/Extended app presentation scaffolding.
- Long-press action menu and basic settings dialog.

## Not implemented yet

Android widgets, home-page editing, real app icons, custom PNG/SVG/GIF artwork, image-library widget, advanced border editor, app lock, freezer, full app manager, and final performance/security hardening remain planned. The initial scaffold has not yet been built or device-tested. See [implementation plan](docs/IMPLEMENTATION-PLAN.md).
