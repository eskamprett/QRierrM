# QRierrM implementation and release plan

## Product scope

QRierrM has exactly two user-facing modes:

| Capability | Simple Mode | Complete Mode |
|---|---:|---:|
| Installed-app launcher surface | Yes | Yes |
| Grid/list and sorting | Yes | Yes |
| Hide/unhide apps | Yes | Yes |
| App groups | Yes | Yes |
| Dock groups | Yes | Yes |
| Home workspace pages | — | Yes |
| App drawer | — | Yes |
| Android widgets | — | Yes |
| Landscape scrolling wallpaper | — | Yes |
| Settings backup/import | Yes | Yes |
| App Manager | Yes | Yes |

Extended Mode and the old Theme Manager workflow are not part of the current two-mode product scope.

## Shared visual system
- Accent: `#A47449`.
- Dark and light appearance.
- Configurable app icon size, shape and border.
- English and Bahasa Indonesia are currently supported.
- App sorting: A–Z, Z–A, recently used, least recently used, installed newest and installed oldest.

## Implemented and committed foundations
- Two-mode first-run selection and Settings mode selector.
- Installed-app discovery, search, grid/list presentation and sorting.
- Group assignment, Dock group placement and hidden-app recovery gestures.
- Complete Mode Home workspace, drawer, app shortcuts and Android widget host foundations.
- Home and Lock Screen wallpaper selection; Complete Mode landscape wallpaper surface.
- App Manager actions for app information, hide/show, lock/unlock and uninstall.
- Native Android biometric/device-credential verification for supported protected actions.
- Settings backup naming, storage routing and validated import.
- Crash logging and defensive app metadata/icon loading.

## Remaining implementation and review
1. Add further languages only with complete translations of every user-facing string. Current UI logic uses many inline English/Indonesian branches, so a third language requires a systematic localization pass rather than adding a language name to the selector.
2. Finish static Android API compatibility review for minSdk 21 and targetSdk 35.
3. Review lifecycle behavior, permissions, SAF persistence, error paths and app-state restoration.
4. Confirm the workflow and release configuration match the two-mode product.
5. Run one final CI build and JVM unit-test suite after the staging revision is explicitly transferred to the workflow-enabled branch.
6. Install and test the resulting APK on Android devices, including API 21-compatible behavior where practical.

## Android platform boundaries
- A normal third-party launcher cannot silently clear another app's data/cache or force-stop arbitrary packages.
- Freezing apps requires Device Owner provisioning and is unavailable to an ordinary install.
- App Lock only gates launch requests routed through QRierrM; it is not system-wide.
- Android controls the final uninstall confirmation and biometric/device-credential UI.
- System wallpaper application and OEM-specific behavior must be verified on physical devices.

## Release configuration
- Application ID: `app.qrierrapps.m`.
- Gradle namespace: `app.qrierr.launcher`.
- minSdk 21; compileSdk/targetSdk 35.
- Version 1.0.0.
- Release APK size target: below 5 MB; not yet measured on the current revision.

## Verification status

Current staging source has not been compiled or tested on a physical Android device. Previous successful builds on older commits do not verify the current staging HEAD. Do not report build-verified or device-tested until the corresponding checks have actually completed.

## Branch and build policy

Implementation is isolated on `work/launcher-completion-staging`. The current GitHub Actions workflow listens to `feature/launcher-foundation` and `work/launcher-completion`, not the staging branch. Do not push staging changes to a workflow-enabled branch or merge to `main` until explicitly authorized. Do not run intermediate builds; prepare for one final build after review.
