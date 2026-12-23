package app.qrierr.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import androidx.documentfile.provider.DocumentFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Captures uncaught crashes and writes reports to QRierrM/.Logs. */
final class CrashLogger {
    private static final String PREFS = "qrierr_storage";
    private static final String TREE_KEY = "documents_tree_uri";
    private static volatile Context appContext;
    private static Thread.UncaughtExceptionHandler previousHandler;
    private CrashLogger() {}

    static synchronized void install(Context context) {
        appContext = context.getApplicationContext();
        if (previousHandler != null) return;
        previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try { writeCrashLog(appContext, thread, error); } catch (Throwable ignored) {}
            if (previousHandler != null) previousHandler.uncaughtException(thread, error);
        });
        flushPending(appContext);
    }

    static void setDocumentsTreeUri(Context context, Uri tree) {
        if (tree == null) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(TREE_KEY, tree.toString()).apply();
        flushPending(context.getApplicationContext());
    }

    private static void writeCrashLog(Context context, Thread thread, Throwable error) throws Exception {
        if (context == null || error == null) return;
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date());
        String filename = "crash-" + stamp + ".log";
        StringWriter trace = new StringWriter();
        error.printStackTrace(new PrintWriter(trace));
        String version = "unknown";
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            version = info.versionName + " (" + info.versionCode + ")";
        } catch (Exception ignored) {}
        String content = "QRierrM crash report\n"
            + "Time: " + new Date() + "\n"
            + "Package: " + context.getPackageName() + "\n"
            + "Version: " + version + "\n"
            + "Thread: " + thread.getName() + "\n"
            + "Device: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n"
            + "Android: " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")\n\n"
            + trace;
        File internal = new File(context.getFilesDir(), "crash-logs");
        if (!internal.exists() && !internal.mkdirs()) return;
        File log = new File(internal, filename);
        try (FileOutputStream out = new FileOutputStream(log)) {
            out.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
        }
        try {
            writeExternal(context, log);
            log.delete();
        } finally {
            // Keep the internal queue bounded even when the SAF destination is unavailable.
            pruneInternal(internal, 10);
        }
    }

    private static void pruneInternal(File directory, int keep) {
        File[] logs = directory.listFiles((dir, name) -> name.endsWith(".log"));
        if (logs == null || logs.length <= keep) return;
        java.util.Arrays.sort(logs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = keep; i < logs.length; i++) logs[i].delete();
    }

    private static void flushPending(Context context) {
        if (context == null) return;
        String tree = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TREE_KEY, null);
        if (tree == null) return;
        File internal = new File(context.getFilesDir(), "crash-logs");
        File[] logs = internal.listFiles((dir, name) -> name.endsWith(".log"));
        if (logs == null) return;
        java.util.Arrays.sort(logs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File log : logs) {
            try { writeExternal(context, log); log.delete(); } catch (Exception ignored) {}
        }
        pruneInternal(internal, 10);
    }

    private static void writeExternal(Context context, File source) throws Exception {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String value = prefs.getString(TREE_KEY, null);
        if (value == null) throw new java.io.IOException("QRierr Documents folder has not been selected.");
        DocumentFile root = DocumentFile.fromTreeUri(context, Uri.parse(value));
        if (root == null || !root.canWrite()) throw new java.io.IOException("QRierr Documents folder is not writable.");
        DocumentFile app = root.findFile("QRierrM");
        if (app == null) app = root.createDirectory("QRierrM");
        if (app == null) throw new java.io.IOException("Cannot create QRierrM folder.");
        DocumentFile hiddenLogs = app.findFile(".Logs");
        if (hiddenLogs == null) hiddenLogs = app.createDirectory(".Logs");
        if (hiddenLogs == null) throw new java.io.IOException("Cannot create hidden log folder.");
        DocumentFile existing = hiddenLogs.findFile(source.getName());
        if (existing != null) existing.delete();
        DocumentFile target = hiddenLogs.createFile("text/plain", source.getName());
        if (target == null) throw new java.io.IOException("Cannot create crash log.");
        try (InputStream in = new java.io.FileInputStream(source);
             OutputStream out = context.getContentResolver().openOutputStream(target.getUri(), "w")) {
            if (out == null) throw new java.io.IOException("Cannot write crash log.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.flush();
        }
        DocumentFile[] listed = hiddenLogs.listFiles();
        if (listed == null || listed.length == 0) return;
        java.util.List<DocumentFile> reports = new java.util.ArrayList<>();
        for (DocumentFile report : listed) {
            if (report != null && report.isFile() && report.getName() != null
                    && report.getName().endsWith(".log")) reports.add(report);
        }
        reports.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        int excess = reports.size() - 20;
        for (int i = 0; i < excess; i++) {
            DocumentFile report = reports.get(i);
            if (!source.getName().equals(report.getName())) report.delete();
        }
    }
}
