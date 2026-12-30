package app.qrierr.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.Intent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.drawable.GradientDrawable;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight app-UID command terminal. It intentionally does not bundle a Linux
 * distribution, package manager, background daemon, or root escalation.
 */
public final class CommandTerminalActivity extends Activity {
    private static final int ACCENT = Color.rgb(164, 116, 73);
    private static final int BG = Color.rgb(18, 20, 18);
    private static final int PANEL = Color.rgb(30, 33, 30);
    private static final int FG = Color.rgb(226, 232, 224);
    private static final int MUTED = Color.rgb(145, 157, 143);
    private static final int MAX_OUTPUT = 56000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<String> history = new ArrayList<>();
    private int historyIndex = 0;
    private File workingDirectory;
    private File commandRoot;
    private TextView output;
    private TextView pathLabel;
    private EditText commandInput;
    private ScrollView outputScroll;
    private volatile Process runningProcess;
    private boolean ctrlArmed;
    private boolean altArmed;
    private boolean closed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        commandRoot = new File(getFilesDir(), "command");
        ensureDirectory(commandRoot);
        for (String name : new String[]{"scripts", "cache", "temp", "logs", "downloads", "config"})
            ensureDirectory(new File(commandRoot, name));
        workingDirectory = getFilesDir();
        for (String item : getPreferences(MODE_PRIVATE).getString("history", "").split("\\n")) {
            if (!item.trim().isEmpty()) history.add(item);
        }
        historyIndex = history.size();
        buildUi();
        append("QRierrM Command Center  •  lightweight shell");
        append("Mode: Native Android shell (app UID; no root privileges)");
        append("Type 'help' for built-in commands.\n");
        append(workingDirectory.getAbsolutePath() + " $ ");
    }

    private void buildUi() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(10), dp(8), dp(10), dp(8));
        page.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 30, ACCENT, true);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(44)));
        back.setOnClickListener(v -> finish());
        LinearLayout titleGroup = new LinearLayout(this);
        titleGroup.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("Command Center", 17, FG, true);
        TextView subtitle = text("QRierrM • Native Terminal", 11, MUTED, false);
        titleGroup.addView(title);
        titleGroup.addView(subtitle);
        header.addView(titleGroup, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView mode = text("APP UID", 10, ACCENT, true);
        mode.setPadding(dp(8), dp(5), dp(8), dp(5));
        mode.setBackground(shape(PANEL, 8));
        header.addView(mode);
        TextView commandGuide = text("☷", 21, ACCENT, true);
        commandGuide.setGravity(Gravity.CENTER);
        commandGuide.setContentDescription("Command list and Freeze setup");
        commandGuide.setPadding(dp(12), dp(5), dp(4), dp(5));
        header.addView(commandGuide, new LinearLayout.LayoutParams(dp(46), dp(44)));
        commandGuide.setOnClickListener(v -> showCommandGuide());
        page.addView(header);

        pathLabel = text(workingDirectory.getAbsolutePath(), 10, MUTED, false);
        pathLabel.setSingleLine(true);
        pathLabel.setPadding(dp(5), dp(6), dp(5), dp(6));
        page.addView(pathLabel);

        outputScroll = new ScrollView(this);
        outputScroll.setFillViewport(true);
        output = text("", 12, FG, false);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextIsSelectable(true);
        output.setFocusable(true);
        output.setPadding(dp(10), dp(10), dp(10), dp(10));
        output.setBackground(shape(PANEL, 9));
        output.setOnClickListener(v -> focusCommandInput());
        outputScroll.setOnClickListener(v -> focusCommandInput());
        outputScroll.addView(output, new ScrollView.LayoutParams(-1, -2));
        page.addView(outputScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout prompt = new LinearLayout(this);
        prompt.setGravity(Gravity.CENTER_VERTICAL);
        prompt.setPadding(0, dp(7), 0, dp(5));
        commandInput = new EditText(this);
        commandInput.setSingleLine(true);
        commandInput.setTextColor(FG);
        commandInput.setHintTextColor(MUTED);
        commandInput.setHint("command…");
        commandInput.setTextSize(13);
        commandInput.setTypeface(Typeface.MONOSPACE);
        commandInput.setPadding(dp(10), dp(8), dp(10), dp(8));
        commandInput.setBackground(shape(PANEL, 8));
        prompt.addView(commandInput, new LinearLayout.LayoutParams(0, dp(46), 1f));
        Button run = button("➤");
        run.setContentDescription("Run command");
        LinearLayout.LayoutParams runLp = new LinearLayout.LayoutParams(dp(48), dp(46));
        runLp.leftMargin = dp(6);
        prompt.addView(run, runLp);
        run.setOnClickListener(v -> executeInput());
        commandInput.setOnEditorActionListener((v, action, event) -> {
            executeInput();
            return true;
        });
        page.addView(prompt);

        addKeyRow(page, new String[]{"ESC", "TAB", "CTRL", "CTRL+C", "CTRL+D", "CTRL+L", "CTRL+U", "CTRL+W", "CTRL+A", "CTRL+E", "CTRL+K", "CTRL+Z", "ALT", "BKSP", "↑", "↓", "←", "→", "HOME", "END", "PGUP", "PGDN"});
        addKeyRow(page, new String[]{"|", "/", "-", "_", "~", "&", ";", ">", "<", "*", "$", "#", "!", "?", "=", "+", "%", ":", "\\", "'", "\"", "(", ")", "[", "]", "{", "}"});
        TextView hint = text("Keys operate on the command line; ↑/↓ browse command history.", 10, MUTED, false);
        hint.setPadding(dp(4), dp(5), dp(4), 0);
        page.addView(hint);
        setContentView(page);
    }

    private void addKeyRow(LinearLayout page, String[] keys) {
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (String key : keys) {
            Button b = button(key);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(44));
            lp.rightMargin = dp(4);
            row.addView(b, lp);
            b.setOnClickListener(v -> handleKey(key));
        }
        horizontal.addView(row);
        page.addView(horizontal, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void handleKey(String key) {
        if ("CTRL".equals(key)) {
            ctrlArmed = !ctrlArmed;
            return;
        }
        if ("CTRL+C".equals(key)) { ctrlArmed = false; cancelCommand(); return; }
        if ("CTRL+D".equals(key)) { ctrlArmed = false; commandInput.setText(""); return; }
        if ("CTRL+L".equals(key)) { ctrlArmed = false; output.setText(""); return; }
        if ("CTRL+U".equals(key)) { ctrlArmed = false; int p = Math.max(0, commandInput.getSelectionStart()); commandInput.getText().delete(0, p); commandInput.setSelection(0); return; }
        if ("CTRL+W".equals(key)) {
            ctrlArmed = false;
            int cursor = Math.max(0, commandInput.getSelectionStart());
            int start = cursor;
            while (start > 0 && Character.isWhitespace(commandInput.getText().charAt(start - 1))) start--;
            while (start > 0 && !Character.isWhitespace(commandInput.getText().charAt(start - 1))) start--;
            commandInput.getText().delete(start, cursor);
            return;
        }
        if ("CTRL+A".equals(key)) { commandInput.selectAll(); return; }
        if ("CTRL+E".equals(key)) { commandInput.setSelection(commandInput.length()); return; }
        if ("CTRL+K".equals(key)) { int p = Math.max(0, commandInput.getSelectionStart()); commandInput.getText().delete(p, commandInput.length()); return; }
        if ("CTRL+Z".equals(key)) { cancelCommand(); return; }
        if ("ALT".equals(key)) { altArmed = !altArmed; return; }
        if ("BKSP".equals(key)) {
            if (altArmed) { altArmed = false; deletePreviousWord(); }
            else {
                int start = Math.max(0, commandInput.getSelectionStart());
                int end = Math.max(0, commandInput.getSelectionEnd());
                if (start == end && start > 0) start--;
                commandInput.getText().delete(Math.min(start, end), Math.max(start, end));
                commandInput.setSelection(Math.min(start, end));
            }
            return;
        }
        if ("PGUP".equals(key)) { outputScroll.post(() -> outputScroll.smoothScrollTo(0, 0)); return; }
        if ("PGDN".equals(key)) { scrollBottom(); return; }
        if ("HOME".equals(key)) { commandInput.setSelection(0); return; }
        if ("END".equals(key)) { commandInput.setSelection(commandInput.length()); return; }
        if ("←".equals(key) || "→".equals(key)) {
            int p = Math.max(0, commandInput.getSelectionStart());
            int next;
            if (altArmed) {
                altArmed = false;
                if ("←".equals(key)) {
                    next = p;
                    while (next > 0 && Character.isWhitespace(commandInput.getText().charAt(next - 1))) next--;
                    while (next > 0 && !Character.isWhitespace(commandInput.getText().charAt(next - 1))) next--;
                } else {
                    next = p;
                    while (next < commandInput.length() && !Character.isWhitespace(commandInput.getText().charAt(next))) next++;
                    while (next < commandInput.length() && Character.isWhitespace(commandInput.getText().charAt(next))) next++;
                }
            } else {
                next = "←".equals(key) ? Math.max(0, p - 1) : Math.min(commandInput.length(), p + 1);
            }
            commandInput.setSelection(next);
            return;
        }
        if ("↑".equals(key)) { browseHistory(-1); return; }
        if ("↓".equals(key)) { browseHistory(1); return; }
        if ("ESC".equals(key)) {
            commandInput.setText("");
            commandInput.clearFocus();
            return;
        }
        if ("TAB".equals(key)) { completeInput(); return; }
        if (ctrlArmed) {
            ctrlArmed = false;
            if ("C".equalsIgnoreCase(key)) { cancelCommand(); return; }
            if ("A".equalsIgnoreCase(key)) { commandInput.selectAll(); return; }
            if ("D".equalsIgnoreCase(key)) { commandInput.setText(""); return; }
            if ("L".equalsIgnoreCase(key)) { output.setText(""); return; }
            if ("U".equalsIgnoreCase(key)) { int p = Math.max(0, commandInput.getSelectionStart()); commandInput.getText().delete(0, p); commandInput.setSelection(0); return; }
        }
        insertText(key);
    }

    private void insertText(String value) {
        int start = Math.max(0, commandInput.getSelectionStart());
        int end = Math.max(0, commandInput.getSelectionEnd());
        commandInput.getText().replace(Math.min(start, end), Math.max(start, end), value);
        commandInput.setSelection(Math.min(start, end) + value.length());
        commandInput.requestFocus();
    }

    private void completeInput() {
        String value = commandInput.getText().toString();
        int cursor = Math.max(0, commandInput.getSelectionStart());
        int start = cursor;
        while (start > 0 && !Character.isWhitespace(value.charAt(start - 1))) start--;
        String token = value.substring(start, cursor);
        int slash = token.lastIndexOf('/');
        String directoryPart = slash >= 0 ? token.substring(0, slash + 1) : "";
        String prefix = slash >= 0 ? token.substring(slash + 1) : token;
        File directory = directoryPart.isEmpty() ? workingDirectory : new File(workingDirectory, directoryPart);
        File[] candidates = directory.listFiles(file -> file.getName().startsWith(prefix));
        if (candidates == null || candidates.length == 0) {
            append("\n(no completion)\n");
            return;
        }
        java.util.Arrays.sort(candidates, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        String common = candidates[0].getName();
        for (int i = 1; i < candidates.length; i++) {
            String next = candidates[i].getName();
            int n = 0;
            while (n < common.length() && n < next.length()
                    && Character.toLowerCase(common.charAt(n)) == Character.toLowerCase(next.charAt(n))) n++;
            common = common.substring(0, n);
        }
        String completed = directoryPart + common;
        if (candidates.length == 1 && candidates[0].isDirectory()) completed += "/";
        else if (candidates.length == 1) completed += " ";
        commandInput.getText().replace(start, cursor, completed);
        commandInput.setSelection(start + completed.length());
        if (candidates.length > 1) {
            StringBuilder choices = new StringBuilder("\n");
            for (File candidate : candidates) choices.append(candidate.getName())
                    .append(candidate.isDirectory() ? "/" : "").append("   ");
            choices.append("\n");
            append(choices.toString());
        }
    }

    private void deletePreviousWord() {
        int cursor = Math.max(0, commandInput.getSelectionStart());
        int start = cursor;
        while (start > 0 && Character.isWhitespace(commandInput.getText().charAt(start - 1))) start--;
        while (start > 0 && !Character.isWhitespace(commandInput.getText().charAt(start - 1))) start--;
        commandInput.getText().delete(start, cursor);
        commandInput.setSelection(start);
    }

    private void browseHistory(int direction) {
        if (history.isEmpty()) return;
        historyIndex = Math.max(0, Math.min(history.size(), historyIndex + direction));
        commandInput.setText(historyIndex == history.size() ? "" : history.get(historyIndex));
        commandInput.setSelection(commandInput.length());
    }

    private void executeInput() {
        final String command = commandInput.getText().toString().trim();
        if (command.isEmpty() || closed) return;
        commandInput.setText("");
        if (history.isEmpty() || !history.get(history.size() - 1).equals(command)) history.add(command);
        historyIndex = history.size();
        persistHistory();
        append("\n" + workingDirectory.getAbsolutePath() + " $ " + command + "\n");
        if ("clear".equals(command)) { output.setText(""); promptAgain(); return; }
        if ("exit".equals(command)) { finish(); return; }
        if ("freezer".equals(command) || "freeze".equals(command)
                || command.startsWith("freeze ") || "shizuku".equals(command)) {
            Intent openFreezer = new Intent(this, MainActivity.class);
            openFreezer.putExtra("open_freezer", true);
            if (command.startsWith("freeze ")) openFreezer.putExtra("freeze_package", command.substring(7).trim());
            if ("shizuku".equals(command)) openFreezer.putExtra("open_shizuku_help", true);
            openFreezer.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(openFreezer);
            finish();
            return;
        }
        if ("help".equals(command)) {
            append("Built-ins: help, clear, pwd, cd [path], history, freezer, freeze [package], shizuku, exit\n");
            append("freezer opens the app list; freeze [package] opens Freezer for a selected package.\n");
            append("shizuku opens the Shizuku setup guide. Use the ☷ icon for the full command list.\n");
            append("Other commands run through /system/bin/sh with QRierrM app permissions.\n");
            append("This is not a Linux distro: no apt/pkg and no root. Shizuku must be installed and started separately.\n");
            promptAgain();
            return;
        }
        if ("pwd".equals(command)) { append(workingDirectory.getAbsolutePath() + "\n"); promptAgain(); return; }
        if ("history".equals(command)) {
            for (int i = 0; i < history.size(); i++) append((i + 1) + "  " + history.get(i) + "\n");
            promptAgain();
            return;
        }
        if (command.equals("cd") || command.startsWith("cd ")) {
            String target = command.length() <= 2 ? System.getenv("HOME") : command.substring(3).trim();
            if (target == null || target.isEmpty() || "~".equals(target)) target = getFilesDir().getAbsolutePath();
            if (target.startsWith("~/")) target = getFilesDir().getAbsolutePath() + target.substring(1);
            File next = new File(target);
            if (!next.isAbsolute()) next = new File(workingDirectory, target);
            try {
                next = next.getCanonicalFile();
                if (next.isDirectory() && next.canRead()) workingDirectory = next;
                else append("cd: directory not found or inaccessible: " + target + "\n");
            } catch (Exception e) { append("cd: " + e.getMessage() + "\n"); }
            pathLabel.setText(workingDirectory.getAbsolutePath());
            promptAgain();
            return;
        }
        worker.execute(() -> runShell(command));
    }

    private void runShell(String command) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder("/system/bin/sh", "-c", command);
            builder.directory(workingDirectory);
            builder.redirectErrorStream(true);
            builder.environment().put("HOME", getFilesDir().getAbsolutePath());
            builder.environment().put("TERM", "dumb");
            process = builder.start();
            runningProcess = process;
            // Commands run non-interactively; close stdin so commands waiting for input receive EOF.
            process.getOutputStream().close();
            StringBuilder result = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    result.append(line).append('\n');
                    if (result.length() > MAX_OUTPUT) {
                        result.append("[output truncated]\n");
                        process.destroy();
                        break;
                    }
                }
            }
            int exit = process.waitFor();
            String text = result.toString();
            main.post(() -> {
                if (closed) return;
                if (!text.isEmpty()) append(text);
                if (exit != 0) append("[exit " + exit + "]\n");
                promptAgain();
            });
        } catch (Exception e) {
            main.post(() -> { if (!closed) { append("Command failed: " + e.getMessage() + "\n"); promptAgain(); } });
        } finally {
            if (runningProcess == process) runningProcess = null;
        }
    }

    private void cancelCommand() {
        Process process = runningProcess;
        if (process != null) process.destroy();
        append("^C\n");
        promptAgain();
    }

    private void promptAgain() {
        pathLabel.setText(workingDirectory.getAbsolutePath());
        append(workingDirectory.getAbsolutePath() + " $ ");
    }

    private void append(String value) {
        if (output == null) return;
        String current = output.getText().toString();
        if (current.length() + value.length() > MAX_OUTPUT)
            current = current.substring(Math.min(current.length(), current.length() / 2));
        output.setText(current + value);
        scrollBottom();
    }

    private void scrollBottom() {
        if (outputScroll != null) outputScroll.post(() -> outputScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void persistHistory() {
        StringBuilder data = new StringBuilder();
        int start = Math.max(0, history.size() - 100);
        for (int i = start; i < history.size(); i++) data.append(history.get(i).replace("\n", " ")).append('\n');
        getPreferences(MODE_PRIVATE).edit().putString("history", data.toString()).apply();
    }

    private void ensureDirectory(File dir) {
        if (!dir.exists()) dir.mkdirs();
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setTextColor(FG);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(10), 0, dp(10), 0);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, shape(ACCENT, 8));
        states.addState(new int[]{android.R.attr.state_focused}, shape(Color.rgb(112, 78, 49), 8));
        states.addState(new int[]{}, shape(PANEL, 8));
        button.setBackground(states);
        return button;
    }

    private void focusCommandInput() {
        if (commandInput == null || closed) return;
        commandInput.requestFocus();
        commandInput.setSelection(commandInput.length());
        InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.showSoftInput(commandInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void showCommandGuide() {
        final String[][] sections = new String[][]{
            {"BASIC TERMINAL",
                "help|Show built-in command help",
                "pwd|Print the current directory",
                "ls -la|List files, including hidden entries",
                "cd [path]|Change the working directory",
                "mkdir folder|Create a directory where permitted",
                "cp source destination|Copy a file where permitted",
                "mv source destination|Move or rename a file",
                "rm file|Delete a file (use carefully)",
                "cat file|Print a text file",
                "head -n 20 file|Show the first 20 lines",
                "tail -n 20 file|Show the last 20 lines",
                "grep -n 'text' file|Find text in a file",
                "find . -name '*.txt'|Find matching files below this folder",
                "df -h|Show mounted storage usage",
                "du -sh folder|Show the size of a folder",
                "clear|Clear terminal output",
                "history|Show recent terminal commands",
                "exit|Close Command Center"},
            {"ANDROID DEVICE INFORMATION",
                "getprop ro.build.version.release|Read the Android version",
                "getprop ro.build.version.sdk|Read the Android API level",
                "getprop ro.product.model|Read the device model",
                "getprop ro.product.manufacturer|Read the manufacturer",
                "getprop ro.build.fingerprint|Read the system build fingerprint",
                "id|Show the terminal process UID and groups",
                "whoami|Show the current shell identity",
                "uptime|Show device uptime when supported",
                "free -h|Show memory information when supported",
                "dumpsys battery|Read battery service information if permitted",
                "pm list packages|List packages visible to this app UID",
                "pm list packages -3|List third-party packages when permitted",
                "pm path package.name|Show an installed package APK path if permitted",
                "settings get system screen_brightness|Read the current screen brightness if permitted"},
            {"QRierrM & FREEZER",
                "freezer|Open QRierrM Freezer",
                "freeze|Open Freezer and choose an app",
                "freeze package.name|Open Freezer for the named package",
                "shizuku|Open Shizuku setup and connection help",
                "help|Show QRierrM built-ins and terminal limitations"}
        };

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(10), dp(8), dp(10), dp(8));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        TextView intro = text(
            "Commands are copied to the terminal input; tap Run to execute. Availability depends on Android version and app permissions. QRierrM does not grant root access.",
            11, MUTED, false);
        intro.setPadding(dp(5), dp(4), dp(5), dp(12));
        content.addView(intro);

        int number = 0;
        for (String[] section : sections) {
            TextView category = text(section[0], 12, ACCENT, true);
            category.setPadding(dp(5), dp(12), dp(5), dp(7));
            content.addView(category);

            LinearLayout header = new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(4), dp(5), dp(4), dp(5));
            header.setBackground(shape(PANEL, 7));
            header.addView(tableCell("#", 10, MUTED, 0.25f));
            header.addView(tableCell("COMMAND", 10, MUTED, 1.15f));
            header.addView(tableCell("FUNCTION", 10, MUTED, 1.55f));
            header.addView(tableCell("COPY", 10, MUTED, 0.55f));
            content.addView(header);

            for (int i = 1; i < section.length; i++) {
                String[] pair = section[i].split("\\|", 2);
                if (pair.length != 2) continue;
                final String command = pair[0];
                number++;
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(4), dp(6), dp(4), dp(6));
                GradientDrawable rowBg = shape(i % 2 == 0 ? PANEL : BG, 7);
                row.setBackground(rowBg);
                row.addView(tableCell(String.valueOf(number), 10, MUTED, 0.25f));
                TextView commandText = tableCell(command, 10, FG, 1.15f);
                commandText.setTypeface(Typeface.MONOSPACE);
                row.addView(commandText);
                row.addView(tableCell(pair[1], 10, MUTED, 1.55f));
                Button copy = button("Copy");
                copy.setTextSize(10);
                copy.setOnClickListener(v -> {
                    android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("QRierrM command", command));
                        android.widget.Toast.makeText(this, "Command copied", android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
                row.addView(copy, new LinearLayout.LayoutParams(0, dp(34), 0.55f));
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.topMargin = dp(2);
                content.addView(row, rowParams);
            }
        }

        TextView note = text(
            "LIMITATIONS\nThe terminal runs as QRierrM's normal app UID. Some Android service commands may return Permission Denied. It is not a Linux distribution and does not include apt/pkg, root, or a full interactive TTY. Shizuku must be installed and started separately. For Android 10 and below, start Shizuku from a computer ADB terminal with the command shown in the Shizuku help page.",
            11, MUTED, false);
        note.setPadding(dp(5), dp(14), dp(5), dp(8));
        content.addView(note);

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Command Library")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .create();
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(shape(BG, 14));
            dialog.getWindow().setLayout(
                Math.min(getResources().getDisplayMetrics().widthPixels - dp(24), dp(620)),
                (int)(getResources().getDisplayMetrics().heightPixels * 0.82f));
        }
    }

    private TextView tableCell(String value, int size, int color, float weight) {
        TextView cell = text(value, size, color, false);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.setPadding(dp(3), dp(2), dp(3), dp(2));
        cell.setMaxLines(3);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, -2, weight));
        return cell;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        closed = true;
        Process process = runningProcess;
        if (process != null) process.destroy();
        worker.shutdownNow();
        super.onDestroy();
    }
}
