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
- Application ID: `app.qrierrapps.m`.
- Minimum SDK 24; target SDK 35.
- Version 1.0.0.
- Accent color: `#A47449`; dark and light appearance.
- QRierrM can be opened from its app icon without becoming the default HOME app. It may also be selected as the Android HOME handler.
- App hiding affects QRierrM only.
- A normal launcher cannot silently freeze/suspend third-party apps. QRierrM must use Android-provided settings or a separately authorized device-owner implementation.
- App Lock is a QRierrM launch gate, not a system-wide lock.
- Target release APK size: below 5 MB. This is a goal, not a verified measurement.

## Current implementation audit

The current work branch includes a responsive first-run mode chooser with all three mode cards visible horizontally, explicit selection followed by a separate centered confirmation button, and an optional Android default-Home role request. The default launcher can later be changed through the Default launcher row in QRierrM Settings, which opens Android Home settings. Other implemented foundations include app discovery, Simple grid/list and sort controls, drawer search/layout/sort controls, drag gesture handling, folder collision checks, persisted Home shortcuts across dynamically growing horizontal workspace pages, drag-to-reorder Home shortcuts, drawer-to-workspace shortcut placement, Android widget add/restore/resize/remove and reorder controls, wallpaper selection, app manager, launcher App Lock with progressive cooldown, and an Extended-only Theme Manager.

The Extended Theme Manager exports named `.qrierrm.theme` ZIP archives directly into `QRierr Documents/QRierrM/Themes` using a persisted Android folder grant; importing remains available through Android's document picker. QRierrM also captures uncaught crashes in `QRierr Documents/QRierrM/.Logs` after the user grants access to the `QRierr Documents` root. The dot-prefixed `.Logs` directory is hidden in file managers that honor hidden-directory conventions. Crash reports are first buffered in private app storage so they can be copied out when the shared folder is selected. The archive contains a JSON manifest, launcher settings, app icon mappings and packaged PNG/JPG/JPEG/GIF/SVG media. Import validates entry paths, duplicate entries, media extensions and archive size limits before applying supported settings. Custom app icons are selected only through the Extended Mode Theme Editor.

The following requirements are **still incomplete or not runtime-verified**:
- Simple Mode visual matching against the Tiny Launcher reference and icon-mask verification on devices.
- Complete/Extended workspace polish: user-managed page creation/deletion/reordering, drag-to-place shortcuts from the drawer, movable widgets and a native animated drawer transition and drag-target polish (the drawer is now an in-activity overlay, not an AlertDialog).
- Stable internal folder IDs and full folder placement/reordering across workspace pages.
- Theme library management still needs rename/delete; wallpaper, app-icon media and supported settings are packaged, while additional theme properties still need full restoration coverage.
- Full settings localization, accessibility, lifecycle/performance review and broader security hardening.
- Automated coverage currently includes ThemeArchive JVM regression tests; broader unit/instrumentation tests and Android device runtime testing remain outstanding.
- Actual APK compilation, install verification and release-size measurement.

## Build policy

**Do not run APK builds while implementation and audit work is in progress.** The manual GitHub Actions workflow builds debug and release APKs and runs JVM unit tests; it also enforces the release APK size target. Build only after the remaining mode-specific requirements above are implemented and reviewed.

All active implementation work is isolated on `work/launcher-completion`. The `main` branch is not modified or merged.
