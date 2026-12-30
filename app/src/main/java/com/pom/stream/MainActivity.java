package com.pom.stream;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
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
import android.widget.ImageView;
import android.graphics.BitmapFactory;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView web;
    private PlayerView playerView;
    private ExoPlayer exoPlayer;
    private FrameLayout playerOverlay;
    private TextView playerTitle;
    private TextView playerProgram;
    private TextView playerNextProgram;
    private TextView playerClock;
    private TextView playerTimeStart;
    private TextView playerTimeEnd;
    private ProgressBar progressBar;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private FrameLayout root;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private ToneGenerator tone;
    private Handler handler = new Handler();
    private Runnable hideOverlayRunnable;
    private boolean controlsVisible = true;
    private String currentUrl = null;
    private String currentTitle = "";
    private String currentUser = "", currentPass = "";
    private boolean triedHls = false;
    private ImageView playerLogo;
    private LinearLayout multiView;
    private TextView multiAdd;
    private final List<ExoPlayer> multiPlayers = new ArrayList<>();
    private final List<TrackInfo> audioTracks = new ArrayList<>();
    private final List<TrackInfo> subtitleTracks = new ArrayList<>();

    private static class TrackInfo {
        String label;
        TrackGroup group;
        int index;
        TrackInfo(String label, TrackGroup group, int index) {
            this.label = label; this.group = group; this.index = index;
        }
    }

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
        playerView.setUseController(false);
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        playerView.setOnClickListener(v -> toggleOverlay());
        root.addView(playerView);

        // ============ OVERLAY ============
        playerOverlay = new FrameLayout(this);
        playerOverlay.setVisibility(View.GONE);
        playerOverlay.setClickable(true);
        playerOverlay.setOnClickListener(v -> toggleOverlay());

        // ============ TOP BAR ============
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(0xAA000000);
        topBar.setPadding(20, 10, 20, 10);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        // back button
        TextView backBtn = makeIcon("←");
        backBtn.setOnClickListener(v -> stopPlayer());
        topBar.addView(backBtn);

        // spacer
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(spacer);

        // clock
        playerClock = makeIcon("");
        topBar.addView(playerClock);

        // subtitle icon
        TextView subBtn = makeIcon("CC");
        subBtn.setOnClickListener(v -> showSubtitleDialog());
        topBar.addView(subBtn);

        TextView addBtn = makeIcon("⊞");
        addBtn.setOnClickListener(v -> web.evaluateJavascript("window.pomAdd()", null));
        topBar.addView(addBtn);

        // audio icon
        TextView audioBtn = makeIcon("♪");
        audioBtn.setOnClickListener(v -> showAudioDialog());
        topBar.addView(audioBtn);

        // settings icon
        TextView setBtn = makeIcon("⚙");
        setBtn.setOnClickListener(v -> showSettingsDialog());
        topBar.addView(setBtn);

        // aspect icon
        TextView aspectBtn = makeIcon("▭");
        aspectBtn.setOnClickListener(v -> showAspectDialog());
        topBar.addView(aspectBtn);

        // more icon
        TextView moreBtn = makeIcon("⋮");
        moreBtn.setOnClickListener(v -> showMoreDialog());
        topBar.addView(moreBtn);

        playerOverlay.addView(topBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP));

        // ============ LEFT / RIGHT ZAP BUTTONS ============
        TextView zapLeft = makeBigButton("‹");
        zapLeft.setOnClickListener(v -> zapChannel(-1));
        FrameLayout.LayoutParams zapLeftLp = new FrameLayout.LayoutParams(
                dp(64), dp(64), Gravity.START | Gravity.CENTER_VERTICAL);
        zapLeftLp.leftMargin = dp(20);
        playerOverlay.addView(zapLeft, zapLeftLp);

        TextView zapRight = makeBigButton("›");
        zapRight.setOnClickListener(v -> zapChannel(1));
        FrameLayout.LayoutParams zapRightLp = new FrameLayout.LayoutParams(
                dp(64), dp(64), Gravity.END | Gravity.CENTER_VERTICAL);
        zapRightLp.rightMargin = dp(20);
        playerOverlay.addView(zapRight, zapRightLp);

        // ============ BOTTOM PANEL ============
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setBackgroundColor(0xAA000000);
        bottomBar.setPadding(30, 20, 30, 20);

        // Row 1: clock + channel name
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        playerTimeStart = new TextView(this);
        playerTimeStart.setTextColor(Color.WHITE);
        playerTimeStart.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        row1.addView(playerTimeStart);

        View spacer2 = new View(this);
        spacer2.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        row1.addView(spacer2);

        playerLogo = new ImageView(this);
        row1.addView(playerLogo, new LinearLayout.LayoutParams(dp(72), dp(44)));

        playerTitle = new TextView(this);
        playerTitle.setTextColor(Color.WHITE);
        playerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        row1.addView(playerTitle);

        bottomBar.addView(row1);

        // Row 2: current program
        playerProgram = new TextView(this);
        playerProgram.setTextColor(Color.WHITE);
        playerProgram.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        playerProgram.setPadding(0, 10, 0, 0);
        bottomBar.addView(playerProgram);

        // Row 3: next program
        playerNextProgram = new TextView(this);
        playerNextProgram.setTextColor(0xFFBBBBBB);
        playerNextProgram.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        playerNextProgram.setPadding(0, 5, 0, 10);
        bottomBar.addView(playerNextProgram);

        // Row 4: progress bar
        LinearLayout row4 = new LinearLayout(this);
        row4.setOrientation(LinearLayout.HORIZONTAL);
        row4.setGravity(Gravity.CENTER_VERTICAL);

        TextView timeStart = new TextView(this);
        timeStart.setTextColor(Color.WHITE);
        timeStart.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        row4.addView(timeStart);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(40);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(0, dp(8), 1f);
        pbLp.setMargins(dp(10), 0, dp(10), 0);
        progressBar.setLayoutParams(pbLp);
        row4.addView(progressBar);

        playerTimeEnd = new TextView(this);
        playerTimeEnd.setTextColor(Color.WHITE);
        playerTimeEnd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        row4.addView(playerTimeEnd);

        bottomBar.addView(row4);

        playerOverlay.addView(bottomBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));

        root.addView(playerOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView makeIcon(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tv.setPadding(dp(15), dp(8), dp(15), dp(8));
        return tv;
    }

    private TextView makeBigButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x66000000);
        gd.setCornerRadius(dp(32));
        tv.setBackground(gd);
        return tv;
    }

    private void toggleOverlay() {
        controlsVisible = !controlsVisible;
        playerOverlay.setVisibility(controlsVisible ? View.VISIBLE : View.GONE);
        if (controlsVisible) {
            if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
            hideOverlayRunnable = () -> {
                playerOverlay.setVisibility(View.GONE);
                controlsVisible = false;
            };
            handler.postDelayed(hideOverlayRunnable, 6000);
        } else {
            if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
        }
    }

    private void showOverlay(String title, String program, String next) {
        playerTitle.setText(title);
        playerProgram.setText(program != null ? program : "");
        playerNextProgram.setText(next != null ? next : "");
        playerClock.setText(getCurrentTime());
        playerOverlay.setVisibility(View.VISIBLE);
        controlsVisible = true;
        if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
        hideOverlayRunnable = () -> {
            playerOverlay.setVisibility(View.GONE);
            controlsVisible = false;
        };
        handler.postDelayed(hideOverlayRunnable, 6000);
    }

    private String getCurrentTime() {
        return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date());
    }

    private void initExoPlayer() {
        if (exoPlayer != null) return;

        DefaultRenderersFactory renderersFactory =
                new DefaultRenderersFactory(this)
                        .setExtensionRendererMode(
                                DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                        );

        exoPlayer = new ExoPlayer.Builder(this, renderersFactory).build();
        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                if (!triedHls && currentUrl != null) {
                    triedHls = true;
                    load(true);
                } else toast("Play error: " + error.getErrorCodeName());
            }
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) stopPlayer();
            }
            @Override
            public void onTracksChanged(Tracks tracks) {
                audioTracks.clear();
                subtitleTracks.clear();
                for (Tracks.Group group : tracks.getGroups()) {
                    if (group.getType() == C.TRACK_TYPE_AUDIO) {
                        for (int i = 0; i < group.length; i++) {
                            if (group.isTrackSupported(i)) {
                                String label = group.getTrackFormat(i).label;
                                audioTracks.add(new TrackInfo(label != null ? label : "Audio " + (audioTracks.size() + 1),
                                        group.getMediaTrackGroup(), i));
                            }
                        }
                    }
                    if (group.getType() == C.TRACK_TYPE_TEXT) {
                        for (int i = 0; i < group.length; i++) {
                            if (group.isTrackSupported(i)) {
                                String label = group.getTrackFormat(i).label;
                                subtitleTracks.add(new TrackInfo(label != null ? label : "Sub " + (subtitleTracks.size() + 1),
                                        group.getMediaTrackGroup(), i));
                            }
                        }
                    }
                }
            }
        });
        playerView.setPlayer(exoPlayer);
    }

    private DefaultMediaSourceFactory sources(String url, String user, String pass) {
        String agent = "PomStream";
        int at = url.indexOf("#User-Agent=");
        if (at >= 0) agent = Uri.decode(url.substring(at + 12).split("&")[0]);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(agent).setAllowCrossProtocolRedirects(true);
        if (user != null && !user.isEmpty()) {
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Authorization", "Basic " + Base64.encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
            http.setDefaultRequestProperties(headers);
        }
        return new DefaultMediaSourceFactory(http);
    }

    private MediaItem item(String url, boolean hls) {
        int hash = url.indexOf('#');
        MediaItem.Builder b = new MediaItem.Builder().setUri(hash < 0 ? url : url.substring(0, hash));
        if (hls) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        return b.build();
    }

    private void load(boolean hls) {
        exoPlayer.setMediaSource(sources(currentUrl, currentUser, currentPass).createMediaSource(item(currentUrl, hls)));
        exoPlayer.prepare();
        exoPlayer.play();
    }

    private void startMulti(String[] urls, String[] names, String user, String pass) {
        stopPlayer();
        stopMulti();
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        multiView = new LinearLayout(this);
        multiView.setOrientation(LinearLayout.VERTICAL);
        multiView.setBackgroundColor(Color.BLACK);
        final List<TextView> labels = new ArrayList<>();
        LinearLayout row = null;
        for (int i = 0; i < urls.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                multiView.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
            final int index = i;
            FrameLayout cell = new FrameLayout(this);
            PlayerView view = new PlayerView(this);
            view.setUseController(false);
            cell.addView(view);
            TextView label = new TextView(this);
            label.setTextColor(Color.WHITE);
            label.setBackgroundColor(i == 0 ? 0xCCFF1F4F : 0x99000000);
            label.setPadding(dp(8), dp(3), dp(8), dp(3));
            label.setText(names[i]);
            labels.add(label);
            cell.addView(label, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
            ExoPlayer p = new ExoPlayer.Builder(this, new DefaultRenderersFactory(this)
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                    .setEnableDecoderFallback(true)).build();
            p.addListener(new Player.Listener() {
                @Override
                public void onPlayerError(PlaybackException error) {
                    labels.get(index).setText(names[index] + " - cannot play");
                }
            });
            view.setPlayer(p);
            p.setVolume(i == 0 ? 1f : 0f);
            p.setMediaSource(sources(urls[i], user, pass).createMediaSource(item(urls[i], false)));
            p.prepare();
            p.play();
            multiPlayers.add(p);
            cell.setOnClickListener(v -> {
                for (int k = 0; k < multiPlayers.size(); k++) {
                    multiPlayers.get(k).setVolume(k == index ? 1f : 0f);
                    labels.get(k).setBackgroundColor(k == index ? 0xCCFF1F4F : 0x99000000);
                }
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        web.setVisibility(View.GONE);
        root.addView(multiView, new FrameLayout.LayoutParams(-1, -1));
        if (urls.length < 4) {
            multiAdd = makeBigButton("+");
            multiAdd.setOnClickListener(v -> web.evaluateJavascript("window.pomAdd()", null));
            root.addView(multiAdd, new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP | Gravity.END));
        }
    }

    private void stopMulti() {
        for (ExoPlayer p : multiPlayers) p.release();
        multiPlayers.clear();
        if (multiAdd != null) {
            root.removeView(multiAdd);
            multiAdd = null;
        }
        if (multiView != null) {
            root.removeView(multiView);
            multiView = null;
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            web.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopMulti();
    }

    private void playUrl(String url, String title, String program, String next) {
        initExoPlayer();
        currentUrl = url;
        currentTitle = title != null ? title : "Streaming";
        web.setVisibility(View.GONE);
        playerLogo.setImageDrawable(null);
        playerView.setVisibility(View.VISIBLE);
        triedHls = false;
        load(false);
        showOverlay(currentTitle, program, next);
    }

    private void stopPlayer() {
        try {
            if (exoPlayer != null) exoPlayer.stop();
        } catch (Exception e) {}
        playerView.setVisibility(View.GONE);
        playerOverlay.setVisibility(View.GONE);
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
        if (multiView != null) stopMulti();
        else if (playerView.getVisibility() == View.VISIBLE) stopPlayer();
        else super.onBackPressed();
    }

    private void showAudioDialog() {
        try {
            if (exoPlayer == null) return;
            if (audioTracks.isEmpty()) { toast("No audio tracks"); return; }
            String[] arr = new String[audioTracks.size()];
            for (int i = 0; i < audioTracks.size(); i++) {
                arr[i] = audioTracks.get(i).label;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Audio Track")
                    .setItems(arr, (dialog, which) -> {
                        try {
                            TrackInfo t = audioTracks.get(which);
                            exoPlayer.setTrackSelectionParameters(
                                    exoPlayer.getTrackSelectionParameters()
                                            .buildUpon()
                                            .setOverrideForType(new TrackSelectionOverride(t.group, t.index))
                                            .build());
                            toast("Audio: " + t.label);
                        } catch (Exception e) { toast("Track error"); }
                    }).show();
        } catch (Exception e) { toast("Track error: " + e.getMessage()); }
    }

    private void showSubtitleDialog() {
        try {
            if (exoPlayer == null) return;
            List<String> names = new ArrayList<>();
            names.add("Off");
            for (TrackInfo t : subtitleTracks) names.add(t.label);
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
                                TrackInfo t = subtitleTracks.get(which - 1);
                                exoPlayer.setTrackSelectionParameters(
                                        exoPlayer.getTrackSelectionParameters()
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                .setOverrideForType(new TrackSelectionOverride(t.group, t.index))
                                                .build());
                            }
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
                            case 2: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH); break;
                            case 3: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL); break;
                            case 4: playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM); break;
                        }
                    }
                }).show();
    }

    private void showSettingsDialog() {
        String[] items = {"Video Info", "Restart", "Close Player"};
        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        toast("URL: " + currentUrl + "\nTitle: " + currentTitle);
                    } else if (which == 1) {
                        if (exoPlayer != null) {
                            exoPlayer.seekTo(0);
                            exoPlayer.play();
                        }
                    } else if (which == 2) {
                        stopPlayer();
                    }
                }).show();
    }

    private void showMoreDialog() {
        String[] items = {"Audio Track", "Subtitle", "Aspect Ratio", "Settings", "Close"};
        new AlertDialog.Builder(this)
                .setTitle("More")
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0: showAudioDialog(); break;
                        case 1: showSubtitleDialog(); break;
                        case 2: showAspectDialog(); break;
                        case 3: showSettingsDialog(); break;
                        case 4: stopPlayer(); break;
                    }
                }).show();
    }

    private void zapChannel(int direction) {
        try {
            if (web != null) {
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
        public void play(final String address, final String user, final String pass,
                         final String title, final String program, final String next) {
            runOnUiThread(() -> {
                try {
                    currentUser = user;
                    currentPass = pass;
                    playUrl(address, title, program, next);
                } catch (Exception e) {
                    toast("Play error: " + e.getMessage());
                }
            });
        }

        @JavascriptInterface public void stopPlayer() { runOnUiThread(() -> MainActivity.this.stopPlayer()); }

        @JavascriptInterface
        public void multi(final String urls, final String names, final String user, final String pass) {
            runOnUiThread(() -> startMulti(urls.split("\n"), names.split("\n"), user, pass));
        }

        @JavascriptInterface
        public void logo(final String base64) {
            runOnUiThread(() -> {
                try {
                    byte[] data = Base64.decode(base64, Base64.DEFAULT);
                    playerLogo.setImageBitmap(BitmapFactory.decodeByteArray(data, 0, data.length));
                } catch (Exception e) { playerLogo.setImageDrawable(null); }
            });
        }

        @JavascriptInterface
        public void choose(final String names) {
            runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Add a picture")
                    .setItems(names.split("\n"), (d, which) -> web.evaluateJavascript("window.pomPicked(" + which + ")", null))
                    .show());
        }

        @JavascriptInterface
        public void open(final String link) {
            if (!link.startsWith("https://")) return;
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
                } catch (Exception e) { toast("No app can open this link"); }
            });
        }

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
