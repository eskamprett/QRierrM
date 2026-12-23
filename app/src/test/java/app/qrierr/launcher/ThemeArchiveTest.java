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
        File destination = new File(temporary.getRoot(), "Imported");
        JSONObject manifest = ThemeArchive.importTheme(archive, destination);

        assertEquals("qrierrm-theme", manifest.getString("format"));
        assertEquals("Sample", manifest.getString("name"));
        assertTrue(new File(destination, "media/icon.png").isFile());
        assertEquals("media/icon.png",
                manifest.getJSONObject("iconMappings").getString("com.example.app"));
    }

    @Test public void exportRejectsPathTraversalAsset() throws Exception {
        File asset = temporary.newFile("icon.png");
        Map<String, File> media = Collections.singletonMap("media/../escape.png", asset);
        try {
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "bad.theme"),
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
            ThemeArchive.exportTheme(new File(temporary.getRoot(), "bad.theme"),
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
}
