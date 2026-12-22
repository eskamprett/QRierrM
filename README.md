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

## Implemented foundation

- Android HOME activity and first-run selection among the three modes.
- Persistent mode, theme, tile orientation/shape, presentation and sorting preferences.
- Installed launcher-app discovery and app launching.
- Real installed-app icons in Simple, Complete and Extended app presentations.
- Live application-name filtering through the launcher search field.
- Simple Mode vertical tiles and horizontally scrollable compact tiles.
- Complete/Extended app presentation scaffolding with grid/list layouts.
- Long-press app actions and launcher settings.

## Not implemented or not verified yet

Home-page editing, Android widgets, custom PNG/SVG/GIF artwork, image-library widget, advanced icon border editor, app lock, freezer, full app manager, and final performance/security hardening remain planned. The project has **not yet been built or device-tested**, so compilation and the under-5-MB release target are not verified. See [implementation plan](docs/IMPLEMENTATION-PLAN.md).
