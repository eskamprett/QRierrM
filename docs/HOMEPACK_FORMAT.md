# QRierrM Homepack format

Homepacks use the same ZIP container and filename extension as Theme Manager:

- File extension: `.qrierrm.theme`
- Archive manifest: `theme.qrrier`
- Container format: `qrierrm-theme`, version 1
- Homepack payload: `settings.homepack`, format `qrierrm-homepack`, version 1

This keeps Theme and Homepack files compatible with the same archive library, import picker, storage locations, and Theme Manager library. A normal theme has no `settings.homepack` object and changes appearance only. A Homepack also restores the Complete Mode workspace.

## Archive layout

```
theme.qrrier
media/
  wallpaper.jpg
  landscape-wallpaper.jpg
  custom-border.png
  icons/
    <icon-assets>
```

The manifest is UTF-8 JSON, written with indentation for inspection and troubleshooting. Assets are referenced by safe relative paths below `media/`. The archive reader rejects path traversal, duplicate entries, undeclared assets, missing references, unsupported media extensions; supported image assets are PNG, JPEG, GIF, SVG, and WebP, excessive entry counts, and oversized content.

## Homepack payload

`settings.homepack` stores:

- `format`, `version`: payload identifier and schema version.
- `mode`: the intended launcher mode (`complete`).
- `gridColumns`, `gridRows`, `gridSpacing`: Complete Mode default workspace grid and icon gap.
- `pageCount`, `currentPage`, `defaultPage`: workspace page count, active page, and preferred start page.
- `pageGrids{}`: optional per-page column, row, and icon-spacing overrides.
- `pageWallpaperAssets{}`: optional page-index-to-image asset mapping.
- `pageTransition`: Complete Mode page transition (`none`, `fade`, or `zoom`).
- `infiniteScroll`, `showPageIndicator`: whether horizontal page navigation wraps at the ends and whether page dots are shown.
- `workspaceLocked`: whether Home Screen editing was locked when the Homepack was saved.
- `shortcuts[]`: package name, page, slot, folder, relative order, and per-shortcut hidden state.
- `hiddenApps[]`: launcher-wide hidden package list, including apps not currently pinned to Home.
- `folders{}`: folder names mapped to member package names.
- `dock`: dock app packages, dock folders, and dock position.
- `gestures`: offline workspace actions (`none`, `drawer`, `settings`, or `options`) for supported gestures.
- `widgets[]`: provider component, label, page, grid coordinates, normalized position, and size percentages.

Theme appearance settings and supported image assets remain in the outer `settings` object and `media/` entries. Page-specific wallpaper images are listed in `pageWallpaperAssets` and use the same safe media asset mechanism.

## Widget restoration

Android AppWidget IDs are local to an installation and are never copied between devices. Homepacks store the provider component and layout only. During restore, QRierrM finds the matching installed provider, allocates a fresh widget ID, and asks Android for binding/configuration approval. If the provider app is missing or the user declines, the descriptor remains queued so it can be retried later.

## Compatibility and limits

Version 1 currently supports up to 25 workspace pages, a 12×12 grid, 500 app shortcuts, 100 widget descriptors, 128 archive entries, a 20 MiB total archive, and 5 MiB per asset. Unknown or malformed Homepack versions are rejected before application. App package names and widget provider components are identifiers, not APKs; QRierrM does not bundle or install third-party apps.

Homepacks are offline files. They do not depend on Buzz Launcher servers, cloud accounts, or community services.
