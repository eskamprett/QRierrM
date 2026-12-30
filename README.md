# QRierrM

QRierrM is a native Android launcher with two experiences: **Simple Mode** and **Complete Mode**.

## Product modes

### Simple Mode
- Compact launcher focused on installed applications.
- App icons and labels with configurable icon size, shape and border.
- Grid/list presentation and app sorting.
- Hidden-app recovery controls and app grouping.

### Complete Mode
- Multi-page Home workspace with app shortcuts, folders, Android widgets and a separate app drawer.
- Per-page grid dimensions, icon spacing, wallpapers, page ordering and default-page selection.
- Configurable swipe-up, swipe-down, double-tap and long-press actions.
- Fade and zoom page transitions; landscape wallpaper panorama remains supported.
- Theme Manager supports visual themes and offline Complete Mode Homepacks using the `.qrierrm.theme` archive.

## Shared features
- Dark and light appearance; accent color `#A47449`.
- English and Bahasa Indonesia interface localization.
- App Manager actions for app info, hide/show, lock/unlock and uninstall.
- Native Android biometric/device-credential verification for supported protected actions.
- Settings backup/import under `QRierr Documents/QRierrM/Setting Backups`.
- Wallpaper selection for Home and Lock Screen, plus Complete Mode landscape wallpaper.
- User-selected `QRierr Documents` storage root via Android Storage Access Framework.
- First-run permission integration panel for storage, Usage Access and optional Shizuku setup.

## Platform and design constraints
- Native Android implementation (Java + Android Views).
- Application ID: `app.qrierrapps.m`.
- Minimum SDK 21; compile/target SDK 35.
- Version 1.0.0.
- App hiding and App Lock affect QRierrM's own launcher surfaces/launch flow; they do not control every Android launch route.
- App freezing requires QRierrM to be provisioned as Android Device Owner. It is not available to an ordinary installation.
- Android controls the final uninstall confirmation and system wallpaper behavior.
- Target release APK size: below 5 MB. This is a goal, not a verified measurement.

## Implementation and verification status

The current implementation branch contains the two-mode launcher foundation, app discovery and sorting, grouping/hiding, multi-page Complete Mode workspace, per-page grid/wallpaper controls, configurable gestures and transitions, widget management, Theme Manager, offline Homepack import/export, permission onboarding, App Manager, native device-authentication gates, and settings backup/import.

The following remain incomplete or require verification:
- Additional interface languages beyond English and Bahasa Indonesia. A third language must cover the complete UI; it must not be exposed as a partial or misleading translation.
- Full source compatibility/build verification on the current revision.
- Android device testing for Homepack round-trip and widget re-binding, per-page wallpaper/grid behavior, wallpaper positioning/system application, landscape page parallax, biometric/device-credential flows, uninstall flow, Usage Access sorting, Dock/group behavior, and lock recovery.
- Device Owner provisioning and freezer runtime verification.
- Accessibility, lifecycle, performance and broader security review.
- Actual APK compilation, installation and release APK size measurement.

## Build policy

Do not run intermediate APK builds while implementation and audit work are in progress. The manual GitHub Actions workflow builds debug and release APKs and runs JVM unit tests; it also enforces the release APK size target. Run one final build only after the implementation and static audit are complete and the staging changes are explicitly moved to the workflow-enabled build branch.

Implementation work remains isolated on `fix/wallpaper-widget-regressions`. Do not merge to `main` without explicit approval.
