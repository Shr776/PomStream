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

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView web;
    private PlayerView playerView;
    private ExoPlayer exoPlayer;
    private FrameLayout playerOverlay;
    private TextView playerTitle;
    private TextView playerProgram;
    private ProgressBar progressBar;
    private LinearLayout controlsPanel;
    private FrameLayout root;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private ToneGenerator tone;
    private Handler handler = new Handler();
    private Runnable hideOverlayRunnable;
    private boolean controlsVisible = false;
    private String currentUrl = null;
    private String currentTitle = "";

    @OptIn(markerClass = UnstableApi.class)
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

        playerView = new PlayerView(this);
        playerView.setVisibility(View.GONE);
        playerView.setUseController(false); // ما کنترل خودمان را داریم
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        root.addView(playerView);

        // OSD overlay
        playerOverlay = new FrameLayout(this);
        playerOverlay.setVisibility(View.GONE);
        playerOverlay.setBackgroundColor(Color.TRANSPARENT);

        // Top panel
        LinearLayout topPanel = new LinearLayout(this);
        topPanel.setOrientation(LinearLayout.VERTICAL);
        topPanel.setBackgroundColor(0xAA000000);
        topPanel.setPadding(40, 40, 40, 30);

        playerTitle = new TextView(this);
        playerTitle.setTextColor(Color.WHITE);
        playerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        topPanel.addView(playerTitle);

        playerProgram = new TextView(this);
        playerProgram.setTextColor(0xFFBBBBBB);
        playerProgram.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        playerProgram.setPadding(0, 10, 0, 0);
        topPanel.addView(playerProgram);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(40);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 12);
        pbLp.setMargins(0, 15, 0, 0);
        progressBar.setLayoutParams(pbLp);
        topPanel.addView(progressBar);

        playerOverlay.addView(topPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP));

        // Bottom controls
        controlsPanel = new LinearLayout(this);
        controlsPanel.setOrientation(LinearLayout.HORIZONTAL);
        controlsPanel.setBackgroundColor(0xCC000000);
        controlsPanel.setPadding(20, 20, 20, 20);
        controlsPanel.setVisibility(View.GONE);
        controlsPanel.setGravity(Gravity.CENTER);

        addControlButton("Audio", v -> showAudioDialog());
        addControlButton("Subtitle", v -> showSubtitleDialog());
        addControlButton("Aspect", v -> showAspectDialog());
        addControlButton("Zap ‹", v -> zapChannel(-1));
        addControlButton("Zap ›", v -> zapChannel(1));
        addControlButton("Close", v -> stopPlayer());

        playerOverlay.addView(controlsPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));

        playerOverlay.setOnClickListener(v -> toggleControls());

        root.addView(playerOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    private void addControlButton(String label, View.OnClickListener listener) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setPadding(20, 15, 20, 15);
        btn.setBackgroundColor(0x44FFFFFF);
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(4, 0, 4, 0);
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
        handler.postDelayed(hideOverlayRunnable, 4000);
    }

    private void showOverlay(String title, String program) {
        playerTitle.setText(title);
        playerProgram.setText(program != null ? program : "");
        playerOverlay.setVisibility(View.VISIBLE);
        controlsPanel.setVisibility(View.GONE);
        controlsVisible = false;
        scheduleHide();
    }

    private void initExoPlayer() {
        if (exoPlayer != null) return;
        DefaultTrackSelector trackSelector = new DefaultTrackSelector(this);
        exoPlayer = new ExoPlayer.Builder(this)
                .setTrackSelector(trackSelector)
                .build();
        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                toast("Play error: " + error.getMessage());
            }
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) stopPlayer();
            }
        });
        playerView.setPlayer(exoPlayer);
    }

    private void playUrl(String url, String title, String program) {
        initExoPlayer();
        currentUrl = url;
        currentTitle = title != null ? title : "Streaming";
        web.setVisibility(View.GONE);
        playerView.setVisibility(View.VISIBLE);
        MediaItem mediaItem = MediaItem.fromUri(url);
        exoPlayer.setMediaItem(mediaItem);
        exoPlayer.prepare();
        exoPlayer.play();
        showOverlay(currentTitle, program);
    }

    private void stopPlayer() {
        try {
            if (exoPlayer != null) {
                exoPlayer.stop();
            }
        } catch (Exception e) {}
        playerView.setVisibility(View.GONE);
        playerOverlay.setVisibility(View.GONE);
        controlsPanel.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        currentUrl = null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (exoPlayer != null) {
                exoPlayer.release();
                exoPlayer = null;
            }
        } catch (Exception e) {}
    }

    @Override
    public void onBackPressed() {
        if (playerView.getVisibility() == View.VISIBLE) stopPlayer();
        else super.onBackPressed();
    }

    private void showAudioDialog() {
        try {
            if (exoPlayer == null) return;
            Tracks tracks = exoPlayer.getCurrentTracks();
            List<String> names = new ArrayList<>();
            List<TrackSelectionOverride> overrides = new ArrayList<>();
            for (Tracks.Group group : tracks.getGroups()) {
                if (group.getType() == C.TRACK_TYPE_AUDIO) {
                    for (int i = 0; i < group.length; i++) {
                        if (group.isTrackSupported(i)) {
                            names.add(group.getTrackFormat(i).label != null
                                    ? group.getTrackFormat(i).label
                                    : "Audio " + (names.size() + 1));
                            overrides.add(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
                        }
                    }
                }
            }
            if (names.isEmpty()) { toast("No audio tracks"); return; }
            String[] arr = names.toArray(new String[0]);
            new AlertDialog.Builder(this)
                    .setTitle("Audio Track")
                    .setItems(arr, (dialog, which) -> {
                        try {
                            exoPlayer.setTrackSelectionParameters(
                                    exoPlayer.getTrackSelectionParameters()
                                            .buildUpon()
                                            .setOverrideForType(overrides.get(which))
                                            .build());
                            scheduleHide();
                        } catch (Exception e) { toast("Track error"); }
                    }).show();
        } catch (Exception e) { toast("Track error: " + e.getMessage()); }
    }

    private void showSubtitleDialog() {
        try {
            if (exoPlayer == null) return;
            Tracks tracks = exoPlayer.getCurrentTracks();
            List<String> names = new ArrayList<>();
            names.add("Off");
            List<TrackSelectionOverride> overrides = new ArrayList<>();
            for (Tracks.Group group : tracks.getGroups()) {
                if (group.getType() == C.TRACK_TYPE_TEXT) {
                    for (int i = 0; i < group.length; i++) {
                        if (group.isTrackSupported(i)) {
                            names.add(group.getTrackFormat(i).label != null
                                    ? group.getTrackFormat(i).label
                                    : "Sub " + (names.size()));
                            overrides.add(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
                        }
                    }
                }
            }
            String[] arr = names.toArray(new String[0]);
            new AlertDialog.Builder(this)
                    .setTitle("Subtitle")
                    .setItems(arr, (dialog, which) -> {
                        try {
                            if (which == 0) {
                                exoPlayer.setTrackSelectionParameters(
                                        exoPlayer.getTrackSelectionParameters()
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build());
                            } else {
                                exoPlayer.setTrackSelectionParameters(
                                        exoPlayer.getTrackSelectionParameters()
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                .setOverrideForType(overrides.get(which - 1))
                                                .build());
                            }
                            scheduleHide();
                        } catch (Exception e) { toast("Subtitle error"); }
                    }).show();
        } catch (Exception e) { toast("Subtitle error: " + e.getMessage()); }
    }

    private void showAspectDialog() {
        String[] aspects = {"Fit", "16:9", "4:3", "Fill", "Zoom"};
        new AlertDialog.Builder(this)
                .setTitle("Aspect Ratio")
                .setItems(aspects, (dialog, which) -> {
                    if (playerView != null) {
                        switch (which) {
                            case 0: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT); break;
                            case 1: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT); break;
                            case 2: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT); break;
                            case 3: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL); break;
                            case 4: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM); break;
                        }
                    }
                    scheduleHide();
                }).show();
    }

    private void zapChannel(int direction) {
        try {
            if (exoPlayer != null && web != null) {
                // از طریق JS درخواست چنل بعدی/قبلی را بفرست
                web.evaluateJavascript("window.pomZap(" + direction + ")", null);
            }
        } catch (Exception e) { toast("Zap error"); }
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
        public void play(final String address, final String user, final String pass, final String title, final String program) {
            runOnUiThread(() -> {
                try {
                    playUrl(address, title, program);
                } catch (Exception e) {
                    toast("Play error: " + e.getMessage());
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

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
