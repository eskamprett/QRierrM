package app.qrierr.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ThemeArchiveTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void exportAndImportPreserveManifestAndMedia() throws Exception {
        File icon = temporary.newFile("icon.png");
        try (FileOutputStream out = new FileOutputStream(icon)) {
            out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G'});
        }

        Map<String, File> media = new HashMap<>();
        media.put("media/icon.png", icon);
        JSONObject settings = new JSONObject().put("dark", true);
        JSONObject mappings = new JSONObject().put("com.example.app", "media/icon.png");
        File archive = new File(temporary.getRoot(), "sample" + ThemeArchive.EXTENSION);

        ThemeArchive.exportTheme(archive, "Sample", settings, mappings, media);
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.FileInputStream(archive))) {
            boolean foundQrrierMetadata = false;
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("theme.qrrier".equals(entry.getName())) foundQrrierMetadata = true;
            }
            assertTrue("Theme metadata must use the .qrrier format", foundQrrierMetadata);
        }
        File destination = new File(temporary.getRoot(), "Imported");
        JSONObject manifest = ThemeArchive.importTheme(archive, destination);

        assertEquals("qrierrm-theme", manifest.getString("format"));
        assertEquals("Sample", manifest.getString("name"));
        assertTrue(new File(destination, "media/icon.png").isFile());
        assertEquals("media/icon.png",
                manifest.getJSONObject("iconMappings").getString("com.example.app"));
    }

    private JSONObject validHomepack() throws Exception {
        JSONObject shortcut = new JSONObject().put("package", "com.example.app")
                .put("page", 0).put("slot", 0).put("folder", "").put("order", 0);
        JSONObject dock = new JSONObject()
                .put("apps", new org.json.JSONArray())
                .put("folders", new org.json.JSONArray().put("Utilities"))
                .put("position", "bottom");
        JSONObject folderShortcut = new JSONObject().put("package", "com.example.folderapp")
                .put("page", 0).put("slot", -1).put("folder", "Utilities").put("order", -1);
        JSONObject widget = new JSONObject().put("provider", "com.example.app/.WidgetProvider")
                .put("label", "Example").put("page", 0).put("order", 0)
                .put("column", 0).put("row", 0).put("xFraction", 0.1).put("yFraction", 0.1)
                .put("width", 75).put("height", 60);
        return new JSONObject().put("format", "qrierrm-homepack").put("version", 1).put("mode", "complete")
                .put("gridColumns", 4).put("gridRows", 5).put("pageCount", 1)
                .put("currentPage", 0).put("defaultPage", 0).put("workspaceLocked", false)
                .put("infiniteScroll", true).put("showPageIndicator", true)
                .put("pageGrids", new JSONObject().put("0", new JSONObject().put("columns", 3).put("rows", 4)))
                .put("pageWallpaperAssets", new JSONObject())
                .put("hiddenApps", new org.json.JSONArray())
                .put("shortcuts", new org.json.JSONArray().put(shortcut).put(folderShortcut))
                .put("folders", new JSONObject().put("Utilities", new org.json.JSONArray().put("com.example.folderapp")))
                .put("dock", dock)
                .put("widgets", new org.json.JSONArray().put(widget));
    }

    @Test public void documentPickerStagingZipCanImportSimpleTheme() throws Exception {
        File archive = new File(temporary.getRoot(), "staged" + ThemeArchive.SIMPLE_EXTENSION);
        ThemeArchive.exportTheme(archive, "Staged", new JSONObject(), new JSONObject(), Collections.emptyMap());
        File stagedZip = new File(temporary.getRoot(), "incoming-theme.zip");
        try (java.io.InputStream in = new java.io.FileInputStream(archive);
             java.io.OutputStream out = new FileOutputStream(stagedZip)) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        }
        JSONObject manifest = ThemeArchive.importTheme(stagedZip, new File(temporary.getRoot(), "StagedImport"));
        assertEquals("qrierrm-theme", manifest.getString("format"));
    }

    @Test public void legacyHomepackArchiveRemainsImportable() throws Exception {
        File legacy = new File(temporary.getRoot(), "old-homepack" + ThemeArchive.LEGACY_EXTENSION);
        JSONObject manifest = new JSONObject().put("format", "qrierrm-theme").put("version", 1)
                .put("name", "Old Homepack")
                .put("settings", new JSONObject().put("homepack", validHomepack()))
                .put("iconMappings", new JSONObject()).put("assets", new org.json.JSONArray());
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(legacy))) {
            zip.putNextEntry(new ZipEntry("theme.qrrier"));
            zip.write(manifest.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        JSONObject imported = ThemeArchive.importTheme(legacy, new File(temporary.getRoot(), "LegacyHomepack"));
        assertTrue(imported.getJSONObject("settings").has("homepack"));
    }

    @Test public void completeHomepackUsesDistinctManifestFormatAndExtension() throws Exception {
        File archive = new File(temporary.getRoot(), "distinct" + ThemeArchive.COMPLETE_EXTENSION);
        ThemeArchive.exportTheme(archive, "Distinct", new JSONObject().put("homepack", validHomepack()),
                new JSONObject(), Collections.emptyMap());
        File destination = new File(temporary.getRoot(), "DistinctImported");
        JSONObject manifest = ThemeArchive.importTheme(archive, destination);
        assertEquals("qrierrm-themec", manifest.getString("format"));
        assertTrue(archive.getName().endsWith(".qrierrm.themec"));
    }

    @Test public void simpleThemeCannotBeExportedWithCompleteExtension() throws Exception {
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "wrong" + ThemeArchive.COMPLETE_EXTENSION),
                    "Wrong", new JSONObject(), new JSONObject(), Collections.emptyMap());
            fail("Expected Simple Theme extension mismatch to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("filename"));
        }
    }

    @Test public void completeHomepackCannotBeExportedWithSimpleExtension() throws Exception {
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "wrong" + ThemeArchive.SIMPLE_EXTENSION),
                    "Wrong", new JSONObject().put("homepack", validHomepack()), new JSONObject(), Collections.emptyMap());
            fail("Expected Complete Homepack extension mismatch to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("filename"));
        }
    }

    @Test public void exportAndImportPreserveHomepackWorkspaceData() throws Exception {
        JSONObject settings = new JSONObject().put("homepack", validHomepack());
        File archive = new File(temporary.getRoot(), "homepack" + ThemeArchive.COMPLETE_EXTENSION);
        ThemeArchive.exportTheme(archive, "Home Layout", settings, new JSONObject(), Collections.emptyMap());
        File destination = new File(temporary.getRoot(), "HomepackImported");
        JSONObject manifest = ThemeArchive.importTheme(archive, destination);
        JSONObject homepack = manifest.getJSONObject("settings").getJSONObject("homepack");
        assertEquals("qrierrm-homepack", homepack.getString("format"));
        assertEquals(4, homepack.getInt("gridColumns"));
        assertEquals("com.example.app", homepack.getJSONArray("shortcuts").getJSONObject(0).getString("package"));
        assertEquals("com.example.app/.WidgetProvider",
                homepack.getJSONArray("widgets").getJSONObject(0).getString("provider"));
    }

    @Test public void homepackCanReferencePerPageWallpaperAssets() throws Exception {
        File wallpaper = temporary.newFile("page-wallpaper.png");
        try (FileOutputStream out = new FileOutputStream(wallpaper)) {
            out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G'});
        }
        JSONObject homepack = validHomepack().put("pageWallpaperAssets",
                new JSONObject().put("0", "media/page-wallpaper.png"));
        JSONObject settings = new JSONObject().put("homepack", homepack);
        Map<String, File> media = Collections.singletonMap("media/page-wallpaper.png", wallpaper);
        File archive = new File(temporary.getRoot(), "page-wallpaper" + ThemeArchive.COMPLETE_EXTENSION);
        ThemeArchive.exportTheme(archive, "Page Wallpaper", settings, new JSONObject(), media);
        File destination = new File(temporary.getRoot(), "PageWallpaperImported");
        JSONObject manifest = ThemeArchive.importTheme(archive, destination);
        assertEquals("media/page-wallpaper.png",
                manifest.getJSONObject("settings").getJSONObject("homepack")
                    .getJSONObject("pageWallpaperAssets").getString("0"));
        assertTrue(new File(destination, "media/page-wallpaper.png").isFile());
    }

    @Test public void exportAndImportAcceptWebpAssets() throws Exception {
        File asset = temporary.newFile("wallpaper.bmp");
        try (FileOutputStream out = new FileOutputStream(asset)) { out.write(new byte[]{'R', 'I', 'F', 'F'}); }
        File archive = new File(temporary.getRoot(), "webp" + ThemeArchive.EXTENSION);
        ThemeArchive.exportTheme(archive, "WebP", new JSONObject(), new JSONObject(),
                Collections.singletonMap("media/wallpaper.bmp", asset));
        File destination = new File(temporary.getRoot(), "WebpImported");
        ThemeArchive.importTheme(archive, destination);
        assertTrue(new File(destination, "media/wallpaper.webp").isFile());
    }

    @Test public void exportRejectsDuplicateHiddenApps() throws Exception {
        JSONObject invalid = validHomepack().put("hiddenApps",
                new org.json.JSONArray().put("com.example.hidden").put("com.example.hidden"));
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "duplicate-hidden" + ThemeArchive.COMPLETE_EXTENSION),
                    "Invalid", new JSONObject().put("homepack", invalid), new JSONObject(), Collections.emptyMap());
            fail("Expected duplicate hidden apps to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("hidden app"));
        }
    }

    @Test public void exportRejectsMalformedOptionalHomepackMetadata() throws Exception {
        JSONObject invalid = validHomepack().put("pageGrids", "not-an-object");
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "bad-page-grid" + ThemeArchive.COMPLETE_EXTENSION),
                    "Invalid", new JSONObject().put("homepack", invalid), new JSONObject(), Collections.emptyMap());
            fail("Expected malformed page grids to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("page grid"));
        }
    }

    @Test public void exportRejectsShortcutsBeyondPerPageGridCapacity() throws Exception {
        JSONObject invalid = validHomepack()
                .put("gridColumns", 2).put("gridRows", 2)
                .put("pageGrids", new JSONObject().put("0", new JSONObject().put("columns", 2).put("rows", 2)));
        org.json.JSONArray shortcuts = invalid.getJSONArray("shortcuts");
        for (int i = 0; i < 4; i++) {
            shortcuts.put(new JSONObject().put("package", "com.example.extra" + i)
                    .put("page", 0).put("slot", -1).put("folder", "").put("order", i + 1));
        }
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "overflow" + ThemeArchive.COMPLETE_EXTENSION),
                    "Overflow", new JSONObject().put("homepack", invalid), new JSONObject(), Collections.emptyMap());
            fail("Expected per-page shortcut overflow to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("more shortcuts"));
        }
    }

    @Test public void exportAcceptsTwelveByTwelveHomepackGrid() throws Exception {
        JSONObject homepack = validHomepack().put("gridColumns", 12).put("gridRows", 12)
                .put("pageGrids", new JSONObject().put("0",
                    new JSONObject().put("columns", 12).put("rows", 12).put("spacing", 4)));
        File archive = new File(temporary.getRoot(), "twelve-grid" + ThemeArchive.COMPLETE_EXTENSION);
        ThemeArchive.exportTheme(archive, "Twelve Grid", new JSONObject().put("homepack", homepack),
                new JSONObject(), Collections.emptyMap());
        assertTrue(archive.isFile());
    }

    @Test public void exportRejectsMalformedHomepackPagingFlags() throws Exception {
        JSONObject invalid = validHomepack().put("infiniteScroll", "yes");
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "bad-paging-flags" + ThemeArchive.COMPLETE_EXTENSION),
                    "Invalid", new JSONObject().put("homepack", invalid), new JSONObject(), Collections.emptyMap());
            fail("Expected invalid Homepack paging flags to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("boolean setting"));
        }
    }

    @Test public void exportRejectsInvalidHomepackGrid() throws Exception {
        JSONObject invalid = validHomepack().put("gridColumns", 99);
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "invalid-homepack" + ThemeArchive.COMPLETE_EXTENSION),
                    "Invalid", new JSONObject().put("homepack", invalid), new JSONObject(), Collections.emptyMap());
            fail("Expected invalid Homepack grid to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("grid"));
        }
    }

    @Test public void importRejectsMalformedHomepackManifest() throws Exception {
        File archive = new File(temporary.getRoot(), "bad-homepack" + ThemeArchive.COMPLETE_EXTENSION);
        JSONObject invalidHomepack = validHomepack().put("gridRows", 99);
        JSONObject settings = new JSONObject().put("homepack", invalidHomepack);
        JSONObject manifest = new JSONObject().put("format", "qrierrm-themec").put("version", 1)
                .put("name", "Bad Homepack").put("settings", settings)
                .put("iconMappings", new JSONObject()).put("assets", new org.json.JSONArray());
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("theme.qrrier"));
            zip.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        File destination = new File(temporary.getRoot(), "BadHomepack");
        File staging = new File(temporary.getRoot(), "BadHomepack.importing");
        try {
            ThemeArchive.importTheme(archive, destination);
            fail("Expected invalid Homepack metadata to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Homepack"));
            assertFalse(destination.exists());
            assertFalse(staging.exists());
        }
    }

    @Test public void exportRejectsPathTraversalAsset() throws Exception {
        File asset = temporary.newFile("icon.png");
        Map<String, File> media = Collections.singletonMap("media/../escape.png", asset);
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "bad" + ThemeArchive.SIMPLE_EXTENSION),
                    "Bad", new JSONObject(), new JSONObject(), media);
            fail("Expected unsafe asset path to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("media/"));
        }
    }

    @Test public void exportRejectsUnsupportedMediaExtension() throws Exception {
        File asset = temporary.newFile("wallpaper.webp");
        Map<String, File> media = Collections.singletonMap("media/wallpaper.webp", asset);
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "bad" + ThemeArchive.SIMPLE_EXTENSION),
                    "Bad", new JSONObject(), new JSONObject(), media);
            fail("Expected unsupported media type to be rejected.");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Unsupported"));
        }
    }

    @Test public void importRejectsMalformedArchiveWithoutLeavingDestination() throws Exception {
        File archive = temporary.newFile("oversized.theme");
        try (FileOutputStream out = new FileOutputStream(archive)) {
            out.write(new byte[1]);
        }
        // The archive is intentionally malformed; parsing must fail without creating a destination.
        File destination = new File(temporary.getRoot(), "Rejected");
        try {
            ThemeArchive.importTheme(archive, destination);
            fail("Expected malformed archive to be rejected.");
        } catch (IOException expected) {
            assertFalse(destination.exists());
        }
    }

    @Test public void importRejectsTraversalAndCleansStagingDirectory() throws Exception {
        File archive = new File(temporary.getRoot(), "traversal.theme");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("theme.qrrier"));
            zip.write(new JSONObject().put("format", "qrierrm-theme").put("version", 1)
                    .put("name", "Bad").put("settings", new JSONObject())
                    .put("iconMappings", new JSONObject()).put("assets", new org.json.JSONArray())
                    .toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("../escape.png"));
            zip.write(new byte[]{1, 2, 3});
            zip.closeEntry();
        }
        File destination = new File(temporary.getRoot(), "Traversal");
        File staging = new File(temporary.getRoot(), "Traversal.importing");
        try {
            ThemeArchive.importTheme(archive, destination);
            fail("Expected traversal entry to be rejected.");
        } catch (IOException expected) {
            assertFalse(destination.exists());
            assertFalse(staging.exists());
            assertFalse(new File(temporary.getRoot(), "escape.png").exists());
        }
    }

    @Test public void exportPreservesExistingArchiveWhenRecoveryBackupExists() throws Exception {
        File output = new File(temporary.getRoot(), "Existing" + ThemeArchive.EXTENSION);
        File backup = new File(temporary.getRoot(), output.getName() + ".previous");
        try (FileOutputStream out = new FileOutputStream(output)) { out.write("original".getBytes()); }
        try (FileOutputStream out = new FileOutputStream(backup)) { out.write("recovery".getBytes()); }
        try {
            ThemeArchive.exportTheme(output, "Replacement", new JSONObject(), new JSONObject(),
                    Collections.emptyMap());
            fail("Expected stale recovery backup to block export.");
        } catch (IOException expected) {
            assertEquals("original", new String(java.nio.file.Files.readAllBytes(output.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8));
            assertTrue(backup.isFile());
        }
    }

}
