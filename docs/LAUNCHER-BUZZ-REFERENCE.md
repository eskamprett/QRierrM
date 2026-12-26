# Launcher Buzz APK Reference Audit

## Source and inspection boundary

Reference APK supplied in this conversation:

- File: `com.buzzpia.aqua.launcher_v1.9.7.07-1090707_Android-4.0.3.apk`
- Package namespace visible in DEX: `com.buzzpia.aqua.launcher`
- Version label is taken from the uploaded filename: 1.9.7.07.
- This is a static APK inspection. The inventory below is based on DEX class-name strings, resource/layout names, and bundled Homepack XML/JSON. It does not claim that every feature was launched and interactively tested on a device, nor does it reconstruct proprietary implementation source code.

## Features evidenced by the APK

### 1. Multi-panel Home / workspace
Evidence includes `Desktop`, `DesktopView`, `DesktopPanelView`, `DesktopPanelsPreview`, `DesktopMultiPanelBgView`, `PanelSettingView`, `XDesktop`, `panel_setting_view.xml`, and `workspace.xml`.

The bundled `assets/homepack/homepack.xml` describes a `workspace` containing a `desktop` with multiple `panel` entries. Each panel can declare its own grid, screenshot, margins, background resource, shortcuts, and widgets. The sample Homepack uses a 5×7 grid and a panel background; another bundled Homepack uses a 12×12 grid. This is concrete evidence for per-panel layout/background data, not merely one global wallpaper.

### 2. Drag-and-drop and item placement
Evidence includes `DesktopItemMover`, `AppWidgetDragView`, `MoveToDesktopZone`, `FolderDropDrawer`, `FolderChildrenArrangeHelper`, and `AllAppsFolderChildrenArrangeHelper`.

The Homepack XML stores shortcut and widget positions as explicit cells (x, y, width, height), not just a sequential list index. It also stores icon preview dimensions, offsets, and scale mode. This supports a grid-aware placement model with variable-size items and drag targets.

### 3. Independent Dock
Evidence includes `Dock`, `DockView`, `XDock`, `dock_view.xml`, and a separate `workspace/dock` section in Homepack XML. Dock data is structurally separate from desktop panel data.

### 4. Widgets
Evidence includes `LauncherAppWidgetHost`, `LauncherAppWidgetHostView`, `LauncherAppWidgetManager`, `AppWidgetBinder`, `AppWidgetDragView`, `AppWidgetsView`, `AppWidgetGroupDetailView`, `AppWidgetItemView`, `XWidget`, and layouts `appwidgets.xml`, `appwidgets_grid.xml`, `appwidgets_item.xml`, `appwidget_group_detail.xml`.

The bundled Homepack contains widget provider IDs and explicit cell rectangles, preview dimensions, and preview offsets. The APK also has separate widget-group detail/grid views.

### 5. App Drawer and app organization
Evidence includes layouts/classes for:
- Grid and horizontal app views: `allapps_grid`, `allapps_horizontal_view`, `AllAppsGridLayout`, `AllAppsHorizontalGrid`.
- List/index views: `allapps_list_row`, `allapps_index_list_view`, `allapps_view_vertical_item`.
- Search and history: `allapps_appsearch_panel`, `allapps_appsearch_list_history_header`, `AppDrawerRootView`.
- Tabs: `AppDrawerTabView`, `appdrawer_tab_view`.
- Folder organization and automatic classification: `FolderAutoClassifyManager`, `FolderAutoClassifyPrefs`, `allapps_folder_auto_classify_setting`, `FolderDetailView`.

### 6. Folders
Evidence includes `Folder`, `FolderIconDrawable`, `FolderDetailView`, `FolderDropDrawer`, `FolderChildrenAdapter`, `FolderEditableChildrenAdapter`, `FolderDesignSettingActivity`, `FolderDecorPrefs`, `FolderShapeSelectDialog`, and folder preview/detail layouts.

This indicates folder contents, arrangement, drag-to-folder handling, visual decoration/shape selection, and automatic folder classification.

### 7. Gestures and navigation
Evidence includes `LauncherGestureManager`, `GestureSettingsActivity`, `MultiTouchGestureDetector`, `SingleTouchGestureDetector`, `FlingUpGestureAnimation`, `GlideDownTwoFingerGestureAnimation`, and gesture settings layouts. The APK also contains app-drawer cycle-scroll settings and multiple desktop transition effects.

### 8. Screen transitions and effects
DEX class names include `CubeTransitionEffect`, `DefaultTransitionEffect`, `FadeInOutTransitionEffect`, `FlipTransitionEffect`, `FlipCrystalTransitionEffect`, `FlipTransparencyTransitionEffect`, `SlideTransitionEffect`, `StackFadeTransitionEffect`, `StairsTransitionEffect`, `WindmillTransitionEffect`, `WipeTransitionEffect`, and `SideZoomOutSlideEffect`. Screen-effect settings and playback classes are also present.

### 9. Wallpaper, panel backgrounds, and visual customization
Evidence includes `BackgroundScreenView`, `DesktopMultiPanelBgView`, `NewHomePackPanelBGItem`, `NewLocalFolderPanelBGItem`, `WallPaperUtils`, `WallpaperMockPanelBgIcon`, `ScreenEffectSettingsActivity`, and Homepack panel background entries. The Homepack XML confirms per-panel background resources. The APK also contains theme wizard, theme template, icon style, and Homepack resources.

### 10. Icon customization and themes
Evidence includes `IconManager`, `IconStyleDownloader`, `IconStyleDrawHelper`, `IconStyleInfo`, `AnimatedIconDrawable`, `AnimatedMyIconLoader`, `MyIconDrawable`, `IconStyleSettings`-related layouts, and `ThemeWizardActivity` / `ThemeWizardCustomizeFragment`. Bundled assets include icon-style JSON, masks, overlays, base/title images, and animated/custom icon files.

### 11. Floating tools and shortcuts
Evidence includes `FloatingLauncherRootLayout`, `FloatingPanelAnimation`, `FloatingPopupAnimation`, `FloatingIconEditActivity`, `FloatingIconCropActivity`, `FloatingFavoriteEditActivity`, `FloatingGestureSettingActivity`, `FloatingSearchEditText`, and corresponding layouts. This points to floating panels/buttons, editable floating icons, favorites, crop/edit tools, and floating gestures.

### 12. Lock screen and security
Evidence includes `LockScreenActivity`, `LockScreenController`, `LockScreenSettingsActivity`, `LockScreenMainView`, `LockScreenView`, `LockScreenPrefs`, `AppLockManager`, `AppDrawerLockManager`, and security/lock layouts. Names also indicate intruder-picture and credential-related screens.

### 13. Backup, restore, and sharing
Evidence includes `BackupFileMaker`, `BackupFileRestorer`, `BackupDBGenerator`, `HomepackBackupExporter`, `HomepackExporter`, `HomepackImporter`, `HomepackShareActivity`, `HomeScreenShareView`, and screenshot/share layouts.

### 14. Additional utilities
The APK includes weather-related views/settings, web-search widget classes, blue-light filter settings/widget, memory-exclude-app settings, accessibility guidance, and launcher import/compatibility classes for other launcher formats.

## QRierrM development recommendations

These are recommendations derived from the evidence above, not claims that Buzz's internal algorithms have been recovered.

### P0 — interaction foundation
1. Implement a single workspace item interaction state machine: `IDLE → PRESS_PENDING → DRAGGING → DROP_COMMIT/CANCEL`. Use touch slop and a short long-press threshold so a tap launches, while a deliberate hold begins dragging.
2. Keep the dragged item represented by a lightweight drag shadow/overlay; do not rebuild the whole Home hierarchy during pointer movement.
3. Calculate drop targets from the actual workspace grid and item bounds. Show a live insertion/placement preview, validate collisions, and commit coordinates only on drop.
4. Support auto-scroll/page switching when dragging near workspace edges. Preserve the original item if the drag is cancelled or the target rejects it.
5. Keep Dock hit-testing and ordering independent of App Controls and independent of workspace panel positions.

### P0 — wallpaper reliability
1. Treat Wallpaper Manager as a persistent navigation state while its page is active. Temporary Gallery/document-picker/system wallpaper handoffs must not be interpreted as an instruction to navigate Home.
2. Keep the Wallpaper Manager page attached behind the picker/editor, restore its state after Activity recreation, and update its previews in place after apply/clear.
3. Use a single serialized wallpaper-operation queue/state so rapid repeated apply/clear taps cannot race each other or release navigation protection early.
4. Track operation generation IDs so an older asynchronous apply cannot overwrite the result of a newer selection.
5. Separate Home, Lock Screen, Landscape, and per-panel backgrounds in the data model. Android system wallpaper is device-wide; per-panel/per-page backgrounds must be rendered by QRierrM itself.

### P1 — workspace model
1. Move from sequential app slots to explicit per-page grid cells with item width/height, as evidenced by Buzz Homepack XML.
2. Store per-panel grid dimensions and background independently.
3. Treat widgets as first-class workspace items with provider ID, cell rectangle, minimum size, resize bounds, and persisted coordinates.
4. Provide a placement planner that finds the nearest free rectangle and prevents overlap with apps, folders, and other widgets.

### P1 — launcher capabilities roadmap
- Multi-page workspace with per-panel background, grid, margins, and transition style.
- Configurable Dock as a separate region/model.
- Widget picker, widget grouping, resize, drag preview, and persistent cell placement.
- App Drawer Grid/List/Horizontal modes, tabs, search history, and automatic folder classification.
- Folder appearance controls, nested/organized contents, and drag-to-folder.
- Gesture assignment and configurable page transition effects.
- Icon packs/custom icons, icon masks/overlays, and theme templates.
- Optional floating shortcuts/panels and Home-screen share/screenshot tools.
- Backup/restore for workspace, wallpaper references, icon settings, folders, and widget placement.

## Compatibility and licensing note

Use this APK as a behavioral and feature reference only. Do not copy proprietary Buzz Launcher code, artwork, bundled icon packs, or Homepack assets into QRierrM. Reimplement the desired behaviors using QRierrM's own code, UI, and assets.