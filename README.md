# QRierrM

QRierrM is a native Android launcher with three selectable experiences. The implementation is being brought into alignment with the product specification before any APK build is run.

## Product modes

### QRierrM: Simple Mode
- Minimal launcher inspired by the supplied Tiny Launcher reference.
- App icon with its name directly underneath; no per-app card backgrounds or grid outlines.
- Sort control and Change View control at the left of the app area.
- Borderless icon grid and compact list presentation.
- Icon shape is a launcher-wide setting (circle, square, rounded square and supported variants).
- No custom app-icon replacement action in app long-press menus.

### QRierrM: Complete Mode
- Conventional launcher structure with a Home workspace and a separate app drawer.
- Home workspace is intended for widgets, shortcuts, apps and folders.
- Swipe-up opens the installed-app drawer.
- Drawer supports grid/list presentation and sorting.
- Custom app-icon replacement is not available in this mode.

### QRierrM: Extended Mode
- All Complete Mode workspace and app-drawer capabilities.
- Theme Manager and Theme Editor in Settings.
- App icon replacement is performed only in Theme Editor, never from app icon tap/long-press menus.
- User themes are named archives with the `.qrierrm.theme` extension.
- Theme archives are intended to contain a manifest, JSON settings, app-to-icon mappings and packaged media assets (PNG, JPG, JPEG, GIF and SVG).
- Default theme and user-created themes are selectable; user themes can be exported and imported.

## Platform and design constraints

- Native Android implementation (Java + Android Views).
- Application ID: `app.qrierr.launcher`.
- Minimum SDK 24; target SDK 35.
- Version 1.0.0.
- Accent color: `#A47449`; dark and light appearance.
- QRierrM can be opened from its app icon without becoming the default HOME app. It may also be selected as the Android HOME handler.
- App hiding affects QRierrM only.
- A normal launcher cannot silently freeze/suspend third-party apps. QRierrM must use Android-provided settings or a separately authorized device-owner implementation.
- App Lock is a QRierrM launch gate, not a system-wide lock.
- Target release APK size: below 5 MB. This is a goal, not a verified measurement.

## Current implementation audit

The repository currently contains a first-run mode chooser, basic installed-app discovery, Simple grid/list controls, sort preference, folder membership, wallpaper selection, app lock, app manager entry points, and a basic AppWidgetHost picker.

The following requirements are **not yet complete or runtime-verified**:
- Tiny Launcher-accurate Simple Mode visual polish and device-specific icon-mask verification.
- Complete Mode's true separate Home workspace and swipe-up app drawer (current screen still renders both in one vertical surface).
- Multi-page workspace, shortcut placement, drag/drop, widget resizing and removal.
- Extended Mode's distinct advanced customization experience.
- Theme Manager, Theme Editor, and a validated portable `.qrierrm.theme` archive with media packaging and import/export.
- Full settings localization and end-to-end persistence validation.
- Accessibility, lifecycle, performance and security hardening.
- Unit/instrumentation tests and Android device runtime testing.

## Build policy

**Do not run APK builds while implementation and audit work is in progress.** Build only after the mode-specific requirements above are implemented, code-reviewed, and the user explicitly approves the final build stage.

All active implementation work is isolated on `work/launcher-completion`. The `main` branch is not modified or merged.
