package app.qrierr.launcher;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Safe container format for QRierrM themes.
 *
 * Archive layout:
 *   theme.qrrier
 *   media/<asset files>
 *   media/<asset files>
 *
 * The class deliberately has no dependency on the UI. Callers must gate theme
 * editing/import/export to the relevant launcher mode (Simple Theme or Complete Homepack).
 */
final class ThemeArchive {
    static final String SIMPLE_EXTENSION = ".qrierrm.themes";
    static final String COMPLETE_EXTENSION = ".qrierrm.themec";
    static final String LEGACY_EXTENSION = ".qrierrm.theme";
    /** Default extension for appearance-only themes. */
    static final String EXTENSION = SIMPLE_EXTENSION;
    private static final String SIMPLE_FORMAT = "qrierrm-theme";
    private static final String COMPLETE_FORMAT = "qrierrm-themec";
    private static final String MANIFEST = "theme.qrrier";
    private static final String LEGACY_MANIFEST = "manifest.json";
    private static final int MAX_ENTRIES = 128;
    private static final long MAX_TOTAL_BYTES = 20L * 1024L * 1024L;
    private static final long MAX_ENTRY_BYTES = 5L * 1024L * 1024L;

    private ThemeArchive() {}

    static boolean isSupportedArchiveName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith(SIMPLE_EXTENSION) || lower.endsWith(COMPLETE_EXTENSION)
            || lower.endsWith(LEGACY_EXTENSION);
    }

    static void exportTheme(File output, String themeName, JSONObject settings,
                            JSONObject iconMappings, Map<String, File> media) throws IOException {
        if (output == null || themeName == null || themeName.trim().isEmpty()) {
            throw new IOException("Theme name and output file are required.");
        }
        if (media != null && media.size() > MAX_ENTRIES - 1) throw new IOException("Too many theme assets.");
        if (settings != null && settings.has("homepack") && settings.optJSONObject("homepack") == null)
            throw new IOException("Complete Homepack payload must be a JSON object.");
        JSONObject homepackData = settings == null ? null : settings.optJSONObject("homepack");
        String expectedExtension = homepackData == null ? SIMPLE_EXTENSION : COMPLETE_EXTENSION;
        if (!output.getName().toLowerCase(java.util.Locale.ROOT).endsWith(expectedExtension)) {
            throw new IOException("Archive filename must end with " + expectedExtension);
        }
        JSONObject manifest = new JSONObject();
        try {
            manifest.put("format", homepackData == null ? SIMPLE_FORMAT : COMPLETE_FORMAT);
            manifest.put("version", 1);
            manifest.put("name", themeName.trim());
            manifest.put("settings", settings == null ? new JSONObject() : settings);
            manifest.put("iconMappings", iconMappings == null ? new JSONObject() : iconMappings);
            JSONArray assets = new JSONArray();
            if (media != null) {
                for (Map.Entry<String, File> item : media.entrySet()) {
                    String archivePath = normalizeAssetPath(item.getKey());
                    File file = item.getValue();
                    if (file == null || !file.isFile() || file.length() > MAX_ENTRY_BYTES) {
                        throw new IOException("Invalid or oversized theme asset: " + archivePath);
                    }
                    assets.put(archivePath);
                }
            }
            manifest.put("assets", assets);
        } catch (JSONException e) {
            throw new IOException("Could not create theme manifest.", e);
        }

        if (homepackData != null) validateHomepack(homepackData);

        File parent = output.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IOException("Cannot create output directory.");
        File temporary = new File(parent, output.getName() + ".tmp");
        long total = 0;
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(temporary)))) {
            byte[] manifestBytes;
            try { manifestBytes = manifest.toString(2).getBytes(StandardCharsets.UTF_8); }
            catch (JSONException error) { throw new IOException("Could not serialize theme manifest.", error); }
            if (manifestBytes.length > 256 * 1024) throw new IOException("Theme manifest exceeds the size limit.");
            total += manifestBytes.length;
            putEntry(zip, MANIFEST, manifestBytes);
            if (media != null) {
                for (Map.Entry<String, File> item : media.entrySet()) {
                    String path = normalizeAssetPath(item.getKey());
                    File file = item.getValue();
                    total += file.length();
                    if (total > MAX_TOTAL_BYTES) throw new IOException("Theme archive exceeds the size limit.");
                    zip.putNextEntry(new ZipEntry(path));
                    try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
                        copyBounded(in, zip, MAX_ENTRY_BYTES);
                    }
                    zip.closeEntry();
                }
            }
        } catch (IOException e) {
            temporary.delete();
            throw e;
        }
        File backup = new File(parent, output.getName() + ".previous");
        if (backup.exists()) {
            temporary.delete();
            throw new IOException("A previous archive backup remains. Preserve it and resolve the backup before exporting again.");
        }
        boolean hadOutput = output.exists();
        if (hadOutput && !output.renameTo(backup)) { temporary.delete(); throw new IOException("Cannot preserve the existing theme archive."); }
        if (!temporary.renameTo(output)) {
            if (hadOutput && !backup.renameTo(output)) {
                throw new IOException("Archive export failed and the previous archive could not be restored.");
            }
            temporary.delete();
            throw new IOException("Cannot finalize theme archive.");
        }
        if (backup.exists()) backup.delete();
    }

    static JSONObject importTheme(File archive, File destinationDirectory) throws IOException {
        if (archive == null || !archive.isFile() || archive.length() > MAX_TOTAL_BYTES) {
            throw new IOException("Invalid or oversized theme archive.");
        }
        if (destinationDirectory == null) throw new IOException("Destination is required.");
        File staging = new File(destinationDirectory.getAbsoluteFile().getParentFile(),
                destinationDirectory.getName() + ".importing");
        if (!deleteTree(staging)) throw new IOException("Cannot clear stale theme import staging data.");
        if (!staging.mkdirs() && !staging.isDirectory()) throw new IOException("Cannot create import staging directory.");

        JSONObject manifest = null;
        Set<String> declaredAssets = new HashSet<>();
        Set<String> seenEntries = new HashSet<>();
        long total = 0;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw new IOException("Theme archive contains too many entries.");
                String name = entry.getName();
                if (!isSafeRelativePath(name) || !seenEntries.add(name)) {
                    throw new IOException("Unsafe or duplicate path in theme archive.");
                }
                if (entry.isDirectory()) { zip.closeEntry(); continue; }
                if (!isSafeRelativePath(name)) throw new IOException("Unsafe path in theme archive.");
                File target = new File(staging, name);
                String canonicalRoot = staging.getCanonicalPath() + File.separator;
                if (!target.getCanonicalPath().startsWith(canonicalRoot)) throw new IOException("Theme entry escapes destination.");
                if (MANIFEST.equals(name) || LEGACY_MANIFEST.equals(name)) {
                    byte[] bytes = readBounded(zip, 256 * 1024);
                    total += bytes.length;
                    try { manifest = new JSONObject(new String(bytes, StandardCharsets.UTF_8)); }
                    catch (JSONException e) { throw new IOException("Invalid theme manifest.", e); }
                    try (FileOutputStream manifestOut = new FileOutputStream(target)) {
                        manifestOut.write(bytes);
                    }
                } else {
                    String normalized = normalizeAssetPath(name);
                    File parent = target.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("Cannot create asset directory.");
                    try (FileOutputStream out = new FileOutputStream(target)) {
                        total += copyBounded(zip, out, MAX_ENTRY_BYTES);
                    }
                    declaredAssets.add(normalized);
                }
                if (total > MAX_TOTAL_BYTES) throw new IOException("Theme archive exceeds the size limit.");
                zip.closeEntry();
            }
        } catch (IOException e) {
            deleteTree(staging);
            throw e;
        }

        if (manifest == null) { deleteTree(staging); throw new IOException("Theme manifest is missing."); }
        try {
            validateManifest(manifest, declaredAssets, archive.getName());
        } catch (IOException e) {
            deleteTree(staging);
            throw e;
        }
        File backup = new File(destinationDirectory.getAbsoluteFile().getParentFile(),
                destinationDirectory.getName() + ".previous");
        if (backup.exists()) {
            deleteTree(staging);
            throw new IOException("A previous theme import backup remains. Preserve it and resolve the backup before importing again.");
        }
        boolean hadDestination = destinationDirectory.exists();
        if (hadDestination && !destinationDirectory.renameTo(backup)) {
            deleteTree(staging);
            throw new IOException("Cannot preserve the existing theme before import.");
        }
        if (!staging.renameTo(destinationDirectory)) {
            if (hadDestination && !backup.renameTo(destinationDirectory)) {
                throw new IOException("Import failed and the previous theme could not be restored.");
            }
            deleteTree(staging);
            throw new IOException("Cannot finalize imported theme.");
        }
        // A failed backup cleanup must never invalidate the successfully imported theme.
        // Keep the backup for recovery; the next import will refuse to overwrite it.
        deleteTree(backup);
        return manifest;
    }

    static JSONObject readManifest(File themeDirectory) throws IOException {
        File file = new File(themeDirectory, MANIFEST);
        if (!file.isFile()) file = new File(themeDirectory, LEGACY_MANIFEST);
        if (!file.isFile() || file.length() > 256 * 1024) throw new IOException("Theme manifest is missing or oversized.");
        try (InputStream in = new FileInputStream(file)) {
            return new JSONObject(new String(readBounded(in, 256 * 1024), StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IOException("Invalid saved theme manifest.", e);
        }
    }

    private static void validateManifest(JSONObject manifest, Set<String> actualAssets,
                                          String archiveName) throws IOException {
        String format = manifest.optString("format");
        JSONObject settings = manifest.optJSONObject("settings");
        JSONObject homepack = settings == null ? null : settings.optJSONObject("homepack");
        String lowerName = archiveName == null ? "" : archiveName.toLowerCase(java.util.Locale.ROOT);
        boolean legacyName = lowerName.endsWith(LEGACY_EXTENSION);
        boolean stagedZip = lowerName.endsWith(".zip");
        boolean legacyComplete = legacyName && SIMPLE_FORMAT.equals(format) && homepack != null;
        boolean complete = COMPLETE_FORMAT.equals(format) || legacyComplete;
        boolean simple = SIMPLE_FORMAT.equals(format) && homepack == null;
        if ((!simple && !complete) || manifest.optInt("version", -1) != 1
                || manifest.optString("name").trim().isEmpty()
                || (complete != (homepack != null))) {
            throw new IOException("Unsupported or malformed QRierrM theme/Homepack archive.");
        }
        boolean extensionMatches = complete
            ? lowerName.endsWith(COMPLETE_EXTENSION) : lowerName.endsWith(SIMPLE_EXTENSION);
        // Import staging uses a neutral .zip filename; the manifest still determines and validates the archive type.
        if (!extensionMatches && !legacyName && !stagedZip) {
            throw new IOException("Archive extension does not match its QRierrM format.");
        }
        JSONObject mappings = manifest.optJSONObject("iconMappings");
        JSONArray assets = manifest.optJSONArray("assets");
        if (settings == null || mappings == null || assets == null || assets.length() > MAX_ENTRIES - 1) {
            throw new IOException("Theme manifest is incomplete.");
        }
        Set<String> expected = new HashSet<>();
        for (int i = 0; i < assets.length(); i++) {
            String path = assets.optString(i, "");
            try {
                if (!expected.add(normalizeAssetPath(path))) throw new IOException("Duplicate asset reference.");
            } catch (IOException e) { throw new IOException("Invalid asset reference in manifest.", e); }
        }
        if (!expected.equals(actualAssets)) throw new IOException("Theme asset list does not match archive contents.");
        if (homepack != null) {
            validateHomepack(homepack);
            JSONObject pageWallpapers = homepack.optJSONObject("pageWallpaperAssets");
            if (pageWallpapers != null) {
                for (java.util.Iterator<String> keys = pageWallpapers.keys(); keys.hasNext();) {
                    String page = keys.next();
                    try {
                        int index = Integer.parseInt(page);
                        if (index < 0 || index >= homepack.optInt("pageCount", 0)
                                || !expected.contains(normalizeAssetPath(pageWallpapers.optString(page, "")))) {
                            throw new IOException("Homepack page wallpaper asset is invalid.");
                        }
                    } catch (NumberFormatException invalid) {
                        throw new IOException("Homepack page wallpaper index is invalid.");
                    }
                }
            }
        }
        for (String assetKey : new String[]{"wallpaperAsset", "landscapeWallpaperAsset", "iconBorderAsset"}) {
            String assetPath = settings.optString(assetKey, "");
            if (!assetPath.isEmpty() && !expected.contains(normalizeAssetPath(assetPath))) {
                throw new IOException("Theme asset is missing from the archive: " + assetKey);
            }
        }
        for (java.util.Iterator<String> keys = mappings.keys(); keys.hasNext();) {
            String packageName = keys.next();
            String path = mappings.optString(packageName, "");
            if (!expected.contains(path)) throw new IOException("Icon mapping references a missing asset.");
        }
    }

    private static void validateHomepack(JSONObject homepack) throws IOException {
        if (!"qrierrm-homepack".equals(homepack.optString("format"))
                || homepack.optInt("version", -1) != 1
                || !"complete".equals(homepack.optString("mode", "complete"))) {
            throw new IOException("Unsupported or malformed QRierrM Homepack.");
        }
        int columns = homepack.optInt("gridColumns", -1);
        int rows = homepack.optInt("gridRows", -1);
        int spacing = homepack.optInt("gridSpacing", 3);
        int pages = homepack.optInt("pageCount", -1);
        if (columns < 2 || columns > 12 || rows < 2 || rows > 12
                || spacing < 0 || spacing > 16 || pages < 1 || pages > 25) {
            throw new IOException("Homepack grid or page settings are out of range.");
        }
        JSONArray shortcuts = homepack.optJSONArray("shortcuts");
        JSONArray widgets = homepack.optJSONArray("widgets");
        JSONObject folders = homepack.optJSONObject("folders");
        JSONObject dock = homepack.optJSONObject("dock");
        if (shortcuts == null || shortcuts.length() > 500 || widgets == null || widgets.length() > 100
                || folders == null || dock == null) {
            throw new IOException("Homepack workspace data is incomplete or oversized.");
        }
        int defaultPage = homepack.optInt("defaultPage", 0);
        int currentPage = homepack.optInt("currentPage", 0);
        if (defaultPage < 0 || defaultPage >= pages || currentPage < 0 || currentPage >= pages)
            throw new IOException("Homepack current or default page is out of range.");
        if (homepack.has("pageGrids") && homepack.optJSONObject("pageGrids") == null)
            throw new IOException("Homepack page grid data is invalid.");
        JSONObject pageGrids = homepack.optJSONObject("pageGrids");
        if (pageGrids != null) {
            for (java.util.Iterator<String> keys = pageGrids.keys(); keys.hasNext();) {
                String key = keys.next();
                int page;
                try { page = Integer.parseInt(key); }
                catch (NumberFormatException invalid) { throw new IOException("Homepack page grid key is invalid."); }
                JSONObject grid = pageGrids.optJSONObject(key);
                if (page < 0 || page >= pages || grid == null
                        || grid.optInt("columns", -1) < 2 || grid.optInt("columns", -1) > 12
                        || grid.optInt("rows", -1) < 2 || grid.optInt("rows", -1) > 12
                        || grid.optInt("spacing", spacing) < 0 || grid.optInt("spacing", spacing) > 16) {
                    throw new IOException("Homepack page grid is out of range.");
                }
            }
        }
        if (homepack.has("hiddenApps") && homepack.optJSONArray("hiddenApps") == null)
            throw new IOException("Homepack hidden app data is invalid.");
        JSONArray hiddenApps = homepack.optJSONArray("hiddenApps");
        if (hiddenApps != null && hiddenApps.length() > 500)
            throw new IOException("Homepack contains too many hidden app records.");
        Set<String> hiddenPackages = new HashSet<>();
        if (hiddenApps != null) for (int i = 0; i < hiddenApps.length(); i++) {
            String packageName = hiddenApps.optString(i, "");
            if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+") || !hiddenPackages.add(packageName))
                throw new IOException("Homepack contains an invalid or duplicate hidden app.");
        }
        Set<String> packages = new HashSet<>();
        Set<String> occupiedSlots = new HashSet<>();
        Set<Integer> shortcutOrders = new HashSet<>();
        Map<Integer, Integer> visibleShortcutCounts = new java.util.HashMap<>();
        Map<String, String> shortcutFolders = new java.util.HashMap<>();
        for (int i = 0; i < shortcuts.length(); i++) {
            JSONObject item = shortcuts.optJSONObject(i);
            if (item == null) throw new IOException("Homepack contains an invalid shortcut.");
            String packageName = item.optString("package", "");
            int page = item.optInt("page", -1);
            int slot = item.optInt("slot", -1);
            int order = item.optInt("order", -1);
            JSONObject pageGrid = pageGrids == null ? null : pageGrids.optJSONObject(String.valueOf(page));
            int pageCapacity = (pageGrid == null ? columns : pageGrid.optInt("columns", columns))
                * (pageGrid == null ? rows : pageGrid.optInt("rows", rows));
            String folder = item.optString("folder", "");
            boolean hidden = item.optBoolean("hidden", false);
            if (item.has("hidden") && !(item.opt("hidden") instanceof Boolean))
                throw new IOException("Homepack shortcut visibility value is invalid.");
            shortcutFolders.put(packageName, folder);
            if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
                    || !packages.add(packageName) || page < 0 || page >= pages
                    || slot < -1 || slot >= pageCapacity || order < -1 || order >= 500
                    || folder.length() > 32 || folder.contains("/") || folder.contains("\\")
                    || ((hidden || !folder.isEmpty()) && (slot != -1 || order != -1))
                    || (!hidden && folder.isEmpty() && order < 0)
                    || (!hidden && folder.isEmpty() && !shortcutOrders.add(order))) {
                throw new IOException("Homepack contains an invalid or duplicate shortcut.");
            }
            if (!hidden && folder.isEmpty()) {
                int countOnPage = visibleShortcutCounts.containsKey(page) ? visibleShortcutCounts.get(page) + 1 : 1;
                visibleShortcutCounts.put(page, countOnPage);
                if (countOnPage > pageCapacity)
                    throw new IOException("Homepack contains more shortcuts than the page grid can display.");
                if (slot >= 0 && !occupiedSlots.add(page + ":" + slot))
                    throw new IOException("Homepack contains duplicate shortcut positions.");
            }
        }
        Set<String> folderMembers = new HashSet<>();
        for (java.util.Iterator<String> keys = folders.keys(); keys.hasNext();) {
            String folder = keys.next();
            JSONArray members = folders.optJSONArray(folder);
            if (folder.trim().isEmpty() || folder.length() > 32 || folder.contains("/") || folder.contains("\\")
                    || members == null || members.length() > 500) {
                throw new IOException("Homepack contains invalid folder data.");
            }
            for (int i = 0; i < members.length(); i++) {
                String packageName = members.optString(i, "");
                if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
                        || !packages.contains(packageName) || !folderMembers.add(packageName)
                        || !folder.equals(shortcutFolders.get(packageName))) {
                    throw new IOException("Homepack folder contains an invalid, duplicate, or mismatched package.");
                }
            }
        }
        for (Map.Entry<String, String> item : shortcutFolders.entrySet()) {
            if (!item.getValue().isEmpty() && !folderMembers.contains(item.getKey())) {
                throw new IOException("Homepack shortcut references a missing folder.");
            }
        }
        Set<Integer> widgetOrders = new HashSet<>();
        for (int i = 0; i < widgets.length(); i++) {
            JSONObject widget = widgets.optJSONObject(i);
            if (widget == null) throw new IOException("Homepack contains an invalid widget descriptor.");
            String provider = widget.optString("provider", "");
            if (!provider.matches("[A-Za-z0-9_.$]+/[A-Za-z0-9_.$]+")) {
                throw new IOException("Homepack contains an invalid widget provider.");
            }
            double x = widget.optDouble("xFraction", -1d);
            double y = widget.optDouble("yFraction", -1d);
            int width = widget.optInt("width", -1);
            int height = widget.optInt("height", -1);
            int page = widget.optInt("page", -1);
            int order = widget.optInt("order", -1);
            JSONObject pageGrid = pageGrids == null ? null : pageGrids.optJSONObject(String.valueOf(page));
            int pageColumns = pageGrid == null ? columns : pageGrid.optInt("columns", columns);
            int pageRows = pageGrid == null ? rows : pageGrid.optInt("rows", rows);
            int column = widget.optInt("column", -1);
            int row = widget.optInt("row", -1);
            if (x < 0d || x > 1d || y < 0d || y > 1d
                    || width < 0 || width > 100 || height < 0 || height > 100
                    || page < 0 || page >= pages || order < 0 || order >= 100 || !widgetOrders.add(order)
                    || column < 0 || column >= pageColumns || row < 0 || row >= pageRows) {
                throw new IOException("Homepack widget geometry is out of range.");
            }
        }
        for (String key : new String[]{"workspaceLocked", "infiniteScroll", "showPageIndicator"}) {
            if (homepack.has(key) && !(homepack.opt(key) instanceof Boolean))
                throw new IOException("Homepack boolean setting is invalid: " + key);
        }
        if (homepack.has("pageWallpaperAssets") && homepack.optJSONObject("pageWallpaperAssets") == null)
            throw new IOException("Homepack page wallpaper data is invalid.");
        if (homepack.has("gestures") && homepack.optJSONObject("gestures") == null)
            throw new IOException("Homepack gesture data is invalid.");
        String pageTransition = homepack.optString("pageTransition", "none");
        if (!("none".equals(pageTransition) || "fade".equals(pageTransition) || "zoom".equals(pageTransition)))
            throw new IOException("Homepack contains an unsupported page transition.");
        JSONObject gestures = homepack.optJSONObject("gestures");
        if (gestures != null) {
            for (String key : new String[]{"swipeUp", "swipeDown", "doubleTap", "longPress"}) {
                String action = gestures.optString(key, "");
                if (!("none".equals(action) || "drawer".equals(action)
                        || "settings".equals(action) || "options".equals(action))) {
                    throw new IOException("Homepack contains an unsupported workspace gesture.");
                }
            }
        }
        JSONArray dockApps = dock.optJSONArray("apps");
        JSONArray dockFolders = dock.optJSONArray("folders");
        String dockPosition = dock.optString("position", "bottom");
        if (dockApps == null || dockApps.length() > 8 || dockFolders == null || dockFolders.length() > 100
                || !("bottom".equals(dockPosition) || "left".equals(dockPosition) || "right".equals(dockPosition))) {
            throw new IOException("Homepack dock data is invalid.");
        }
        Set<String> dockPackages = new HashSet<>();
        for (int i = 0; i < dockApps.length(); i++) {
            String packageName = dockApps.optString(i, "");
            if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+") || !dockPackages.add(packageName)) {
                throw new IOException("Homepack dock contains an invalid or duplicate app.");
            }
        }
        Set<String> dockFolderNames = new HashSet<>();
        for (int i = 0; i < dockFolders.length(); i++) {
            String folder = dockFolders.optString(i, "");
            if (folder.trim().isEmpty() || folder.length() > 32 || folder.contains("/") || folder.contains("\\")
                    || !folders.has(folder) || !dockFolderNames.add(folder))
                throw new IOException("Homepack dock contains an invalid or duplicate folder.");
        }
    }

    private static String normalizeAssetPath(String path) throws IOException {
        if (path == null || !path.startsWith("media/") || !isSafeRelativePath(path)) {
            throw new IOException("Theme assets must be stored below media/.");
        }
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".svg") || lower.endsWith(".webp"))) {
            throw new IOException("Unsupported theme media type.");
        }
        return path;
    }

    private static boolean isSafeRelativePath(String path) {
        if (path == null || path.isEmpty() || path.startsWith("/") || path.indexOf('\\') >= 0
                || path.indexOf(':') >= 0 || path.contains("\u0000")) return false;
        String[] parts = path.split("/");
        for (String part : parts) if (part.isEmpty() || ".".equals(part) || "..".equals(part)) return false;
        return true;
    }

    private static void putEntry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static long copyBounded(InputStream in, java.io.OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[8192];
        long count = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            count += read;
            if (count > limit) throw new IOException("Theme entry exceeds the size limit.");
            out.write(buffer, 0, read);
        }
        return count;
    }

    private static byte[] readBounded(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copyBounded(in, out, limit);
        return out.toByteArray();
    }

    private static boolean deleteTree(File file) {
        if (file == null || !file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) return false;
            for (File child : children) {
                if (!deleteTree(child)) return false;
            }
        }
        return !file.exists() || file.delete();
    }
}
