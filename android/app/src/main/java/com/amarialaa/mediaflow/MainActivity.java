package com.amarialaa.mediaflow;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.documentfile.provider.DocumentFile;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.UUID;

public final class MainActivity extends ComponentActivity {
    private static final String PREFS = "mediaflow";
    private static final String FOLDER_KEY = "destination_uri";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private EditText urlInput;
    private Spinner formatSpinner;
    private TextView destinationLabel;
    private TextView statusLabel;
    private ProgressBar progressBar;
    private Button downloadButton;
    private Button cancelButton;
    private volatile boolean cancelRequested;
    private volatile String activeProcessId;
    private Uri destinationUri;
    private ActivityResultLauncher<Uri> folderPicker;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(16, 21, 18));
        getWindow().setNavigationBarColor(Color.rgb(16, 21, 18));
        folderPicker = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
            if (uri == null) return;
            final int flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION |
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            try { getContentResolver().takePersistableUriPermission(uri, flags); }
            catch (SecurityException ignored) { }
            destinationUri = uri;
            getPreferences(MODE_PRIVATE).edit().putString(FOLDER_KEY, uri.toString()).apply();
            updateDestinationLabel();
        });
        buildUi();
        String savedUri = getPreferences(MODE_PRIVATE).getString(FOLDER_KEY, null);
        if (savedUri != null) destinationUri = Uri.parse(savedUri);
        updateDestinationLabel();
        try {
            YoutubeDL.getInstance().init(getApplicationContext());
            FFmpeg.getInstance().init(getApplicationContext());
        } catch (Exception e) {
            showStatus("The download engine could not start: " + shortMessage(e), true);
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(30), dp(24), dp(24));
        page.setBackgroundColor(Color.rgb(16, 21, 18));
        scroll.addView(page);

        TextView title = text("MediaFlow", 30, Color.rgb(244, 255, 246), true);
        page.addView(title);
        TextView subtitle = text("Save songs one by one to a folder on this device.", 15, Color.rgb(173, 188, 176), false);
        subtitle.setPadding(0, dp(6), 0, dp(24));
        page.addView(subtitle);

        page.addView(text("YouTube or Spotify link", 14, Color.rgb(228, 236, 230), true));
        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("Paste a playlist, album, track, or video link");
        urlInput.setTextColor(Color.WHITE);
        urlInput.setHintTextColor(Color.rgb(130, 145, 134));
        urlInput.setTextSize(15);
        urlInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        urlInput.setBackgroundColor(Color.rgb(30, 40, 33));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, -2);
        inputParams.topMargin = dp(8);
        page.addView(urlInput, inputParams);

        TextView formatTitle = text("Audio format", 14, Color.rgb(228, 236, 230), true);
        LinearLayout.LayoutParams fmtTitleParams = new LinearLayout.LayoutParams(-1, -2);
        fmtTitleParams.topMargin = dp(20);
        page.addView(formatTitle, fmtTitleParams);
        formatSpinner = new Spinner(this);
        ArrayAdapter<String> formatAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"MP3", "M4A", "FLAC"});
        formatSpinner.setAdapter(formatAdapter);
        LinearLayout.LayoutParams fmtParams = new LinearLayout.LayoutParams(-1, dp(48));
        fmtParams.topMargin = dp(4);
        page.addView(formatSpinner, fmtParams);

        TextView saveTitle = text("Save to", 14, Color.rgb(228, 236, 230), true);
        LinearLayout.LayoutParams saveTitleParams = new LinearLayout.LayoutParams(-1, -2);
        saveTitleParams.topMargin = dp(19);
        page.addView(saveTitle, saveTitleParams);
        destinationLabel = text("Choose a destination folder", 13, Color.rgb(173, 188, 176), false);
        destinationLabel.setPadding(0, dp(8), 0, dp(9));
        page.addView(destinationLabel);
        Button chooseButton = secondaryButton("Choose folder…");
        chooseButton.setOnClickListener(v -> folderPicker.launch(null));
        page.addView(chooseButton);

        statusLabel = text("Ready. Downloads run on this device.", 14, Color.rgb(173, 188, 176), false);
        statusLabel.setPadding(0, dp(22), 0, dp(9));
        page.addView(statusLabel);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        page.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(8)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = dp(18);
        page.addView(actions, actionParams);
        downloadButton = primaryButton("Download");
        downloadButton.setOnClickListener(v -> startDownload());
        actions.addView(downloadButton);
        cancelButton = secondaryButton("Cancel");
        cancelButton.setEnabled(false);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(-2, -2);
        cancelParams.leftMargin = dp(10);
        actions.addView(cancelButton, cancelParams);
        cancelButton.setOnClickListener(v -> cancelDownload());

        TextView footnote = text("MediaFlow Android · No cloud download service or access key", 12, Color.rgb(130, 145, 134), false);
        footnote.setPadding(0, dp(24), 0, 0);
        page.addView(footnote);
        setContentView(scroll);
    }

    private void startDownload() {
        final String url = urlInput.getText().toString().trim();
        if (url.isEmpty()) { showStatus("Paste a YouTube or Spotify link first.", true); return; }
        if (destinationUri == null) { showStatus("Choose where to save your songs first.", true); return; }
        try {
            DocumentFile folder = DocumentFile.fromTreeUri(this, destinationUri);
            if (folder == null || !folder.isDirectory() || !folder.canWrite()) {
                showStatus("That folder is no longer available. Choose it again.", true);
                return;
            }
        } catch (Exception e) {
            showStatus("Choose the destination folder again.", true);
            return;
        }
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(urlInput.getWindowToken(), 0);
        cancelRequested = false;
        downloadButton.setEnabled(false);
        cancelButton.setEnabled(true);
        progressBar.setIndeterminate(true);
        showStatus("Reading the link…", false);
        final String selectedFormat = formatSpinner.getSelectedItem().toString().toLowerCase(Locale.ROOT);
        new Thread(() -> download(url, selectedFormat), "mediaflow-download").start();
    }

    private void download(String inputUrl, String format) {
        int saved = 0;
        try {
            Python python = Python.getInstance();
            PyObject engine = python.getModule("android_engine");
            String result = engine.callAttr("read_items", inputUrl, getFilesDir().getAbsolutePath()).toString();
            JSONArray items = new JSONArray(result);
            File stageRoot = new File(getCacheDir(), "mediaflow-downloads");
            if (!stageRoot.exists() && !stageRoot.mkdirs()) throw new IllegalStateException("Cannot prepare temporary download storage.");
            String processId = UUID.randomUUID().toString();
            activeProcessId = processId;
            for (int i = 0; i < items.length(); i++) {
                if (cancelRequested) break;
                JSONObject item = items.getJSONObject(i);
                final int number = i + 1;
                final int count = items.length();
                String title = item.optString("title", "Track " + number);
                String artist = item.optString("artist", "");
                String sourceUrl = item.optString("url", inputUrl);
                if (sourceUrl.startsWith("https://open.spotify.com/")) {
                    sourceUrl = engine.callAttr("find_audio_url", title, artist).toString();
                }
                String label = count > 1 ? number + "/" + count + " · " + title : title;
                updateStatus("Downloading " + label, 0);
                File stage = new File(stageRoot, "item-" + number);
                deleteTree(stage);
                if (!stage.mkdirs()) throw new IllegalStateException("Cannot prepare temporary download storage.");
                YoutubeDLRequest request = new YoutubeDLRequest(sourceUrl);
                request.addOption("--ignore-config");
                request.addOption("--no-playlist");
                request.addOption("--no-mtime");
                request.addOption("--newline");
                request.addOption("--extract-audio");
                request.addOption("--audio-format", format);
                request.addOption("--audio-quality", "0");
                request.addOption("--output", new File(stage, "%(title).180B.%(ext)s").getAbsolutePath());
                YoutubeDL.getInstance().execute(request, processId, (percent, eta, line) -> {
                    int progress = Math.max(0, Math.min(100, Math.round(percent)));
                    updateStatus("Downloading " + label + " · " + progress + "%", progress);
                    return kotlin.Unit.INSTANCE;
                });
                if (cancelRequested) break;
                File audio = findAudioFile(stage);
                if (audio == null) throw new IllegalStateException("No audio file was created for " + title);
                String outName = safeName(String.format(Locale.ROOT, "%03d - %s - %s.%s", number,
                        artist.isEmpty() ? "YouTube" : artist, title, format));
                copyToDestination(audio, outName);
                deleteTree(stage);
                saved++;
                final int done = saved;
                updateStatus("Saved " + done + (done == 1 ? " song" : " songs") + " · " + title, 100);
            }
            final int completed = saved;
            final boolean cancelled = cancelRequested;
            mainHandler.post(() -> showStatus(cancelled
                    ? "Stopped. " + completed + " song(s) already saved remain in your folder."
                    : "Finished. " + completed + " song(s) saved to your chosen folder.", false));
        } catch (Exception e) {
            final String message = shortMessage(e);
            mainHandler.post(() -> showStatus("Could not finish: " + message, true));
        } finally {
            activeProcessId = null;
            mainHandler.post(() -> {
                progressBar.setIndeterminate(false);
                progressBar.setProgress(0);
                downloadButton.setEnabled(true);
                cancelButton.setEnabled(false);
            });
        }
    }

    private void cancelDownload() {
        cancelRequested = true;
        showStatus("Stopping after the current item…", false);
        String id = activeProcessId;
        if (id != null) {
            try { YoutubeDL.getInstance().destroyProcessById(id); }
            catch (Exception ignored) { }
        }
    }

    private void copyToDestination(File source, String requestedName) throws Exception {
        DocumentFile folder = DocumentFile.fromTreeUri(this, destinationUri);
        if (folder == null || !folder.canWrite()) throw new IllegalStateException("The selected destination is unavailable.");
        String name = requestedName;
        int suffix = 2;
        while (folder.findFile(name) != null) {
            int dot = requestedName.lastIndexOf('.');
            name = (dot < 0 ? requestedName : requestedName.substring(0, dot)) + " (" + suffix++ + ")" +
                    (dot < 0 ? "" : requestedName.substring(dot));
        }
        String mime = name.endsWith(".flac") ? "audio/flac" : (name.endsWith(".m4a") ? "audio/mp4" : "audio/mpeg");
        DocumentFile output = folder.createFile(mime, name);
        if (output == null) throw new IllegalStateException("Android could not create " + name);
        try (InputStream in = new FileInputStream(source);
             OutputStream out = getContentResolver().openOutputStream(output.getUri(), "w")) {
            if (out == null) throw new IllegalStateException("Android could not open the destination file.");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        } catch (Exception e) {
            output.delete();
            throw e;
        }
    }

    private static File findAudioFile(File directory) {
        File[] files = directory.listFiles();
        if (files == null) return null;
        for (File file : files) {
            if (file.isFile() && (file.getName().endsWith(".mp3") || file.getName().endsWith(".m4a") || file.getName().endsWith(".flac"))) return file;
        }
        return null;
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private static String safeName(String value) {
        String safe = value.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (safe.startsWith(".")) safe = safe.substring(1);
        return safe.length() > 220 ? safe.substring(0, 220) : safe;
    }

    private void updateDestinationLabel() {
        if (destinationLabel == null) return;
        if (destinationUri == null) { destinationLabel.setText("Choose a destination folder"); return; }
        DocumentFile folder = DocumentFile.fromTreeUri(this, destinationUri);
        destinationLabel.setText(folder == null ? "Choose a destination folder again" : "Selected: " + folder.getName());
    }

    private void updateStatus(String message, int progress) {
        mainHandler.post(() -> {
            statusLabel.setText(message);
            progressBar.setIndeterminate(false);
            progressBar.setProgress(progress);
        });
    }

    private void showStatus(String message, boolean error) {
        if (statusLabel == null) return;
        statusLabel.setText(message);
        statusLabel.setTextColor(error ? Color.rgb(255, 160, 150) : Color.rgb(173, 188, 176));
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button primaryButton(String label) { return styledButton(label, true); }
    private Button secondaryButton(String label) { return styledButton(label, false); }
    private Button styledButton(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(Color.WHITE);
        button.setPadding(dp(18), dp(8), dp(18), dp(8));
        button.setBackgroundColor(primary ? Color.rgb(44, 164, 86) : Color.rgb(39, 51, 43));
        return button;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private static String shortMessage(Exception error) {
        String text = error.getMessage();
        if (text == null || text.trim().isEmpty()) text = error.getClass().getSimpleName();
        return text.length() > 240 ? text.substring(text.length() - 240) : text;
    }
}
