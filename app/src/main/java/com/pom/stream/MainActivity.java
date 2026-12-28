package com.pom.stream;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView web;
    private VLCVideoLayout vlcLayout;
    private FrameLayout playerOverlay;
    private LinearLayout topBar;
    private TextView playerTitle;
    private TextView playerProgram;
    private ProgressBar progressBar;
    private LinearLayout controlsPanel;
    private LibVLC libVLC;
    private MediaPlayer vlcPlayer;
    private FrameLayout root;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private ToneGenerator tone;
    private Handler handler = new Handler();
    private Runnable hideOverlayRunnable;
    private boolean controlsVisible = false;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        root = new FrameLayout(this);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setBackgroundColor(0xFF0B0720);
        web.addJavascriptInterface(new Bridge(), "Pom");
        web.loadUrl("file:///android_asset/index.html");
        root.addView(web);

        vlcLayout = new VLCVideoLayout(this);
        vlcLayout.setVisibility(View.GONE);
        root.addView(vlcLayout);

        // ===== OSD OVERLAY =====
        playerOverlay = new FrameLayout(this);
        playerOverlay.setVisibility(View.GONE);
        playerOverlay.setBackgroundColor(0x66000000); // نیمه‌شفاف تیره

        // Top panel: title + program + progress
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setBackgroundColor(0xAA000000);
        topBar.setPadding(40, 40, 40, 30);

        playerTitle = new TextView(this);
        playerTitle.setTextColor(Color.WHITE);
        playerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        topBar.addView(playerTitle);

        playerProgram = new TextView(this);
        playerProgram.setTextColor(0xFFBBBBBB);
        playerProgram.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        playerProgram.setPadding(0, 10, 0, 0);
        topBar.addView(playerProgram);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(40);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 12);
        pbLp.setMargins(0, 15, 0, 0);
        progressBar.setLayoutParams(pbLp);
        topBar.addView(progressBar);

        playerOverlay.addView(topBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
        ));

        // Bottom controls: Audio, Info, Menu, Subtitle, Close
        controlsPanel = new LinearLayout(this);
        controlsPanel.setOrientation(LinearLayout.HORIZONTAL);
        controlsPanel.setBackgroundColor(0xCC000000);
        controlsPanel.setPadding(20, 20, 20, 20);
        controlsPanel.setVisibility(View.GONE);
        controlsPanel.setGravity(Gravity.CENTER);

        addControlButton("🎵 Audio", v -> showTrackDialog(true));
        addControlButton("ℹ Info", v -> showInfoDialog());
        addControlButton("☰ Menu", v -> showAspectDialog());
        addControlButton("💬 Sub", v -> showTrackDialog(false));
        addControlButton("✕ Close", v -> stopPlayer());

        playerOverlay.addView(controlsPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
        ));

        playerOverlay.setOnClickListener(v -> toggleControls());

        root.addView(playerOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        ArrayList<String> args = new ArrayList<>();
        args.add("-vvv");
        libVLC = new LibVLC(this, args);
        vlcPlayer = new MediaPlayer(libVLC);

        setContentView(root);
    }

    private void addControlButton(String label, View.OnClickListener listener) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setPadding(25, 15, 25, 15);
        btn.setBackgroundColor(0x44FFFFFF);
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(5, 0, 5, 0);
        btn.setLayoutParams(lp);
        controlsPanel.addView(btn);
    }

    private void toggleControls() {
        controlsVisible = !controlsVisible;
        controlsPanel.setVisibility(controlsVisible ? View.VISIBLE : View.GONE);
        if (controlsVisible) {
            if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
        } else {
            scheduleHide();
        }
    }

    private void scheduleHide() {
        if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
        hideOverlayRunnable = () -> {
            playerOverlay.setVisibility(View.GONE);
            controlsPanel.setVisibility(View.GONE);
            controlsVisible = false;
        };
        handler.postDelayed(hideOverlayRunnable, 5000);
    }

    private void showOverlay(String title, String program) {
        playerTitle.setText(title);
        playerProgram.setText(program != null ? program : "");
        playerOverlay.setVisibility(View.VISIBLE);
        controlsPanel.setVisibility(View.GONE);
        controlsVisible = false;
        scheduleHide();
    }

    private void showTrackDialog(boolean audio) {
        try {
            MediaPlayer.TrackDescription[] tracks = audio
                    ? vlcPlayer.getAudioTracks()
                    : vlcPlayer.getSpuTracks();
            if (tracks == null || tracks.length == 0) {
                toast(audio ? "No audio tracks" : "No subtitles");
                return;
            }
            String[] names = new String[tracks.length];
            for (int i = 0; i < tracks.length; i++) names[i] = tracks[i].name;
            new AlertDialog.Builder(this)
                    .setTitle(audio ? "Audio Track" : "Subtitle")
                    .setItems(names, (dialog, which) -> {
                        if (audio) vlcPlayer.setAudioTrack(tracks[which].id);
                        else vlcPlayer.setSpuTrack(tracks[which].id);
                        scheduleHide();
                    }).show();
        } catch (Exception e) { toast("Track error: " + e.getMessage()); }
    }

    private void showAspectDialog() {
        String[] aspects = {"Fit", "16:9", "4:3", "Fill"};
        String[] values = {null, "16:9", "4:3", "fill"};
        new AlertDialog.Builder(this)
                .setTitle("Aspect Ratio")
                .setItems(aspects, (dialog, which) -> {
                    try { vlcPlayer.setAspectRatio(values[which]); scheduleHide(); }
                    catch (Exception e) { toast("Aspect error: " + e.getMessage()); }
                }).show();
    }

    private void showInfoDialog() {
        new AlertDialog.Builder(this)
                .setTitle(playerTitle.getText())
                .setMessage("Streaming via PomStream\n\nUse the web panel for full EPG details.")
                .setPositiveButton("OK", null).show();
    }

    private void stopPlayer() {
        try { vlcPlayer.stop(); vlcPlayer.detachViews(); } catch (Exception e) {}
        vlcLayout.setVisibility(View.GONE);
        playerOverlay.setVisibility(View.GONE);
        controlsPanel.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (vlcPlayer != null) { vlcPlayer.stop(); vlcPlayer.release(); }
            if (libVLC != null) libVLC.release();
        } catch (Exception e) {}
    }

    private final class Bridge {
        @JavascriptInterface
        public void get(final int id, final String address, final String user, final String pass) {
            pool.execute(() -> {
                boolean ok = false; String data = "";
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
                    c.setConnectTimeout(6000); c.setReadTimeout(15000);
                    if (!user.isEmpty()) {
                        String key = Base64.encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                        c.setRequestProperty("Authorization", "Basic " + key);
                    }
                    if (c.getResponseCode() == 200) {
                        try (InputStream in = c.getInputStream()) {
                            ByteArrayOutputStream out = new ByteArrayOutputStream();
                            byte[] buf = new byte[16384];
                            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                            data = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                            ok = true;
                        }
                    } else data = text("HTTP " + c.getResponseCode());
                    c.disconnect();
                } catch (Exception e) { data = text(e.getClass().getSimpleName()); }
                final String js = "window.pomReply(" + id + "," + ok + ",'" + data + "')";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            });
        }
        private String text(String s) {
            return Base64.encodeToString(s.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        }

        @JavascriptInterface
        public void play(final String address, final String user, final String pass,
                         final String title, final String program) {
            runOnUiThread(() -> {
                try {
                    web.setVisibility(View.GONE);
                    vlcLayout.setVisibility(View.VISIBLE);
                    vlcPlayer.attachViews(vlcLayout, null, false, false);
                    Media media = new Media(libVLC, Uri.parse(address));
                    media.setHWDecoderEnabled(true, false);
                    if (user != null && !user.isEmpty()) {
                        media.addOption(":http-user=" + user);
                        media.addOption(":http-pwd=" + pass);
                    }
                    media.addOption(":network-caching=1000");
                    media.addOption(":clock-jitter=0");
                    media.addOption(":clock-synchro=0");
                    vlcPlayer.setMedia(media);
                    media.release();
                    vlcPlayer.play();
                    showOverlay(title != null ? title : "Streaming", program);
                } catch (Exception e) {
                    toast("Play error: " + e.getMessage());
                    web.setVisibility(View.VISIBLE);
                    vlcLayout.setVisibility(View.GONE);
                }
            });
        }

        @JavascriptInterface public void stopPlayer() { runOnUiThread(() -> stopPlayer()); }

        @JavascriptInterface
        public void picture(String base64, boolean share) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, "PomStream_" + System.currentTimeMillis() + ".jpg");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PomStream");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(Base64.decode(base64, Base64.DEFAULT));
                }
                if (share) {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    runOnUiThread(() -> startActivity(Intent.createChooser(i, "Share")));
                } else runOnUiThread(() -> toast("Saved in Pictures/PomStream"));
            } catch (Exception e) { runOnUiThread(() -> toast("Could not save the picture")); }
        }

        @JavascriptInterface
        public void beep(int ms) {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, ms);
        }
    }

    @Override
    public void onBackPressed() {
        if (vlcLayout.getVisibility() == View.VISIBLE) stopPlayer();
        else super.onBackPressed();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
