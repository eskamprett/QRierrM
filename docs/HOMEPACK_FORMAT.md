# QRierrM Theme and Homepack archive formats

QRierrM uses one compact, readable ZIP container implementation with **two distinct file extensions and manifest formats**:

| Launcher mode | File extension | Manifest format | Payload |
|---|---|---|---|
| Simple Mode | `.qrierrm.themes` | `qrierrm-theme`, version 1 | Appearance, wallpaper, icon mappings and theme assets |
| Complete Mode | `.qrierrm.themec` | `qrierrm-themec`, version 1 | Complete Mode appearance plus an offline Buzz-style Homepack |

Both archives use the UTF-8, indented JSON manifest `theme.qrrier`, with media stored under safe relative `media/` paths. This keeps the format human-readable and avoids duplicating archive code. New exports must use the extension matching their manifest and payload. The former `.qrierrm.theme` extension remains import-only for compatibility with older QRierrM archives.

## Simple Mode theme payload

A Simple Mode theme has no `settings.homepack` object. Its outer `settings` object stores supported appearance settings; `iconMappings` maps installed package names to bundled icon assets. Wallpaper and custom icon-border images are copied into the archive when available.

## Complete Mode Homepack payload

A Complete Mode archive includes `settings.homepack`, format `qrierrm-homepack`, version 1. It stores:

- `mode`: intended launcher mode (`complete`).
- `gridColumns`, `gridRows`, `gridSpacing`: default workspace grid and icon gap.
- `pageCount`, `currentPage`, `defaultPage`: workspace pages and initial page.
- `pageGrids{}`: optional per-page column, row, and spacing overrides.
- `pageWallpaperAssets{}`: optional page-index-to-wallpaper asset mapping.
- `pageTransition`: page transition (`none`, `fade`, or `zoom`).
- `infiniteScroll`, `showPageIndicator`: wraparound paging and page-dot visibility.
- `workspaceLocked`: whether Home Screen editing was locked.
- `shortcuts[]`: app package, page, slot, folder, order, and visibility.
- `hiddenApps[]`: hidden package names, including apps not pinned to Home.
- `folders{}`: folder names mapped to member package names.
- `dock`: dock apps, folders, and position.
- `gestures`: offline actions (`none`, `drawer`, `settings`, or `options`).
- `widgets[]`: provider component, label, page, grid coordinates, normalized position, and size.

The outer `settings` object also stores the supported theme appearance and the archive's referenced image assets. The reader rejects path traversal, duplicate entries, undeclared or missing assets, unsupported media extensions, excessive entry counts, and oversized content.

## Widget restoration

Android AppWidget IDs belong to a particular installation and are never copied between devices. Homepacks store the provider component and layout only. During restore, QRierrM finds the matching installed provider, allocates a fresh widget ID, and asks Android for binding/configuration approval. If the provider app is missing or the user declines, the descriptor remains queued so it can be retried later.

## Compatibility and limits

Version 1 supports up to 25 workspace pages, a 12×12 grid, 500 app shortcuts, 100 widget descriptors, 128 archive entries, a 20 MiB total archive, and 5 MiB per asset. Unknown or malformed versions are rejected before application. Package names and widget provider components are identifiers, not APKs; QRierrM does not bundle or install third-party apps.

Complete Mode Homepacks are offline files. They do not depend on Buzz Launcher servers, cloud accounts, network synchronization, or community services.
