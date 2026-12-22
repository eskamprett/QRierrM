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

## Implemented source features

- Android HOME activity and first-run selection among the three modes.
- Persistent mode, theme, tile orientation/shape, presentation and sorting preferences.
- Installed launcher-app discovery, real app icons and live application-name search.
- Simple Mode vertical tiles and horizontally scrollable compact tiles.
- Complete/Extended app presentation with grid/list layouts and a basic Android AppWidgetHost picker/restore surface.
- Configurable app-icon border visibility, rounded/circle/square border shape, and HEX border color.
- Per-app launcher PIN gate using a random salt and PBKDF2-HMAC-SHA256 credential hash; unlocking a protected app from QRierrM requires the PIN.
- App Manager shortcuts to Android App Info/storage settings, user-confirmed uninstall, and hide/restore apps within QRierrM.
- Launcher-level hide/restore for unused apps, plus Freezer limitation information explaining why ordinary launchers cannot silently suspend apps.

## Not implemented or not verified yet

Editable multi-page home screens, widget resizing/removal and polished workspace placement, custom PNG/JPG/JPEG/GIF/SVG app-icon overrides are implemented; the image-library widget, hue picker, advanced icon editor, privileged app freezing, cache clearing/force-stop controls, and final performance/security hardening remain planned. Android App Lock is only a QRierrM launch gate; it cannot prevent launching the same app from other launchers or system entry points.

The app is exposed both as a normal app-drawer launch target and as an optional Android HOME handler. Opening QRierrM from its app icon does **not** require selecting it as the default launcher. First launch presents three visual mode cards (brand above the preview, mode title below it). English is the default language; Bahasa Indonesia is selectable in Settings. Per-app overflow menus include Open, Hide/Show, Freeze guidance, Lock/Unlock, Uninstall, App info and custom icon selection. Custom icons accept PNG, JPG/JPEG, GIF and SVG; SVG is rendered with AndroidSVG.\n\nThe latest source changes are committed, but the build for the final commit and installation/runtime behavior still need verification. See [implementation plan](docs/IMPLEMENTATION-PLAN.md).
