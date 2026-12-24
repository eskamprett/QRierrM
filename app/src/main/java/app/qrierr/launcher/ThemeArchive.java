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
 * editing/import/export to Extended Mode.
 */
final class ThemeArchive {
    static final String EXTENSION = ".qrierrm.theme";
    private static final String MANIFEST = "theme.qrrier";
    private static final String LEGACY_MANIFEST = "manifest.json";
    private static final int MAX_ENTRIES = 128;
    private static final long MAX_TOTAL_BYTES = 20L * 1024L * 1024L;
    private static final long MAX_ENTRY_BYTES = 5L * 1024L * 1024L;

    private ThemeArchive() {}

    static void exportTheme(File output, String themeName, JSONObject settings,
                            JSONObject iconMappings, Map<String, File> media) throws IOException {
        if (output == null || themeName == null || themeName.trim().isEmpty()) {
            throw new IOException("Theme name and output file are required.");
        }
        if (media != null && media.size() > MAX_ENTRIES - 1) throw new IOException("Too many theme assets.");
        JSONObject manifest = new JSONObject();
        try {
            manifest.put("format", "qrierrm-theme");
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

        File parent = output.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IOException("Cannot create output directory.");
        File temporary = new File(parent, output.getName() + ".tmp");
        long total = 0;
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(temporary)))) {
            byte[] manifestBytes = manifest.toString().getBytes(StandardCharsets.UTF_8);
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
            validateManifest(manifest, declaredAssets);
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

    private static void validateManifest(JSONObject manifest, Set<String> actualAssets) throws IOException {
        if (!"qrierrm-theme".equals(manifest.optString("format")) || manifest.optInt("version", -1) != 1
                || manifest.optString("name").trim().isEmpty()) {
            throw new IOException("Unsupported or malformed QRierrM theme.");
        }
        JSONObject settings = manifest.optJSONObject("settings");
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
        String wallpaperAsset = settings.optString("wallpaperAsset", "");
        if (!wallpaperAsset.isEmpty()) {
            String normalizedWallpaper = normalizeAssetPath(wallpaperAsset);
            if (!expected.contains(normalizedWallpaper)) throw new IOException("Wallpaper asset is missing from the archive.");
        }
        for (java.util.Iterator<String> keys = mappings.keys(); keys.hasNext();) {
            String packageName = keys.next();
            String path = mappings.optString(packageName, "");
            if (!expected.contains(path)) throw new IOException("Icon mapping references a missing asset.");
        }
    }

    private static String normalizeAssetPath(String path) throws IOException {
        if (path == null || !path.startsWith("media/") || !isSafeRelativePath(path)) {
            throw new IOException("Theme assets must be stored below media/.");
        }
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".svg"))) {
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
