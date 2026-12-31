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
    private org.videolan.libvlc.LibVLC vlc;
    private org.videolan.libvlc.MediaPlayer vlcPlayer;
    private org.videolan.libvlc.util.VLCVideoLayout vlcView;
    private org.videolan.libvlc.LibVLC multiVlc;
    private final List<org.videolan.libvlc.MediaPlayer> multiSoft = new ArrayList<>();
    private boolean firstFrame;
    /* sound but no picture (typical for 4:2:2): switch to the software decoder */
    private final Runnable watchdog = () -> {
        if (currentUrl != null && vlcView == null && !firstFrame
                && exoPlayer.getCurrentTracks().containsType(androidx.media3.common.C.TRACK_TYPE_VIDEO)) startVlc();
    };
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
        if (android.os.Build.VERSION.SDK_INT < 29) {
            requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
        }

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setBackgroundColor(0xFF0B0720);
        web.addJavascriptInterface(new Bridge(), "Pom");
        web.loadUrl("file:///android_asset/" + (isTv() ? "tv.html" : "index.html"));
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

        TextView vlcBtn = makeIcon("VLC");
        vlcBtn.setOnClickListener(v -> startVlc());
        topBar.addView(vlcBtn);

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
        highlight(tv);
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
        highlight(tv);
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
                } else startVlc();
            }
            @Override
            public void onRenderedFirstFrame() {
                firstFrame = true;
            }
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) stopPlayer();
            }
            @Override
            public void onTracksChanged(Tracks tracks) {
                if (tracks.containsType(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                        && !tracks.isTypeSupported(androidx.media3.common.C.TRACK_TYPE_VIDEO)) {
                    web.post(() -> startVlc());
                }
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
        firstFrame = false;
        web.removeCallbacks(watchdog);
        web.postDelayed(watchdog, 9000);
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
        final org.videolan.libvlc.MediaPlayer[] soft = new org.videolan.libvlc.MediaPlayer[urls.length];
        final int[] active = {0};
        LinearLayout row = null;
        for (int i = 0; i < urls.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                multiView.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
            final int index = i;
            final String url = urls[i];
            // the receiver password goes to the receiver only, never to IPTV servers
            final boolean receiver = url.contains(":8001/");
            final String u = receiver ? user : "";
            final String pw = receiver ? pass : "";
            final FrameLayout cell = new FrameLayout(this);
            final PlayerView view = new PlayerView(this);
            view.setUseController(false);
            cell.addView(view);
            TextView label = new TextView(this);
            label.setTextColor(Color.WHITE);
            label.setBackgroundColor(i == 0 ? 0xCCFF1F4F : 0x99000000);
            label.setPadding(dp(8), dp(3), dp(8), dp(3));
            label.setText(names[i]);
            labels.add(label);
            cell.addView(label, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
            final ExoPlayer p = new ExoPlayer.Builder(this, new DefaultRenderersFactory(this)
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                    .setEnableDecoderFallback(true)).build();
            final Runnable software = () -> {
                if (multiView == null || !multiPlayers.contains(p) || soft[index] != null) return;
                p.stop();
                view.setVisibility(View.GONE);
                if (multiVlc == null) multiVlc = newVlc();
                soft[index] = new org.videolan.libvlc.MediaPlayer(multiVlc);
                multiSoft.add(soft[index]);
                org.videolan.libvlc.util.VLCVideoLayout layout = new org.videolan.libvlc.util.VLCVideoLayout(this);
                cell.addView(layout, 0);
                soft[index].attachViews(layout, null, false, false);
                soft[index].setEventListener(event -> {
                    if (event.type == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) {
                        labels.get(index).setText(names[index] + " - cannot play");
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.Playing) {
                        soft[index].setVolume(active[0] == index ? 100 : 0);
                    }
                });
                playVlc(multiVlc, soft[index], url, u, pw);
            };
            final boolean[] triedPlaylist = {receiver};
            final boolean[] picture = {false};
            p.addListener(new Player.Listener() {
                @Override
                public void onPlayerError(PlaybackException error) {
                    if (!triedPlaylist[0]) {
                        triedPlaylist[0] = true;
                        p.setMediaSource(sources(url, u, pw).createMediaSource(item(url, true)));
                        p.prepare();
                    } else cell.post(software);
                }
                @Override
                public void onRenderedFirstFrame() {
                    picture[0] = true;
                }
                @Override
                public void onTracksChanged(Tracks tracks) {
                    if (tracks.containsType(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                            && !tracks.isTypeSupported(androidx.media3.common.C.TRACK_TYPE_VIDEO)) cell.post(software);
                }
            });
            view.setPlayer(p);
            p.setVolume(i == 0 ? 1f : 0f);
            p.setMediaSource(sources(url, u, pw).createMediaSource(item(url, false)));
            p.prepare();
            p.play();
            multiPlayers.add(p);
            cell.postDelayed(() -> {
                if (!picture[0] && multiPlayers.contains(p)
                        && p.getCurrentTracks().containsType(androidx.media3.common.C.TRACK_TYPE_VIDEO)) software.run();
            }, 9000);
            highlight(cell);
            cell.setOnClickListener(v -> {
                active[0] = index;
                for (int k = 0; k < multiPlayers.size(); k++) {
                    multiPlayers.get(k).setVolume(k == index ? 1f : 0f);
                    if (soft[k] != null) soft[k].setVolume(k == index ? 100 : 0);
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
        for (org.videolan.libvlc.MediaPlayer m : multiSoft) {
            m.setEventListener(null);
            m.stop();
            m.detachViews();
            m.release();
        }
        multiSoft.clear();
        if (multiVlc != null) {
            multiVlc.release();
            multiVlc = null;
        }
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

    private org.videolan.libvlc.LibVLC newVlc() {
        ArrayList<String> options = new ArrayList<>();
        options.add("--network-caching=1500");
        options.add("--http-reconnect");
        return new org.videolan.libvlc.LibVLC(this, options);
    }

    private void playVlc(org.videolan.libvlc.LibVLC lib, org.videolan.libvlc.MediaPlayer player,
                         String address, String user, String pass) {
        String url = address;
        String agent = null;
        int hash = url.indexOf('#');
        if (hash >= 0) {
            if (url.startsWith("#User-Agent=", hash)) agent = Uri.decode(url.substring(hash + 12).split("&")[0]);
            url = url.substring(0, hash);
        }
        if (user != null && !user.isEmpty()) {
            url = url.replaceFirst("://", "://" + Uri.encode(user) + ":" + Uri.encode(pass) + "@");
        }
        org.videolan.libvlc.Media media = new org.videolan.libvlc.Media(lib, Uri.parse(url));
        media.setHWDecoderEnabled(false, false);
        if (agent != null) media.addOption(":http-user-agent=" + agent);
        player.setMedia(media);
        media.release();
        player.play();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (vlcView != null) stopPlayer();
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
        stopVlc();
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
        else if (vlcView != null || playerView.getVisibility() == View.VISIBLE) stopPlayer();
        else if (isTv()) web.evaluateJavascript("window.tvBack ? window.tvBack() : false", r -> {
            if (!"true".equals(r)) finish();
        });
        else super.onBackPressed();
    }

    private volatile java.net.Socket telnetSocket;
    private volatile java.util.concurrent.LinkedBlockingQueue<String> telnetQueue;

    private void toPage(String script) {
        web.post(() -> web.evaluateJavascript(script, null));
    }

    /* minimal telnet client: refuses all options, logs in, then sends queued lines */
    private void runTelnet(String host, String user, String pass,
                           java.util.concurrent.LinkedBlockingQueue<String> queue) {
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress(host, 23), 6000);
            telnetSocket = socket;
            socket.setSoTimeout(250);
            java.io.InputStream in = socket.getInputStream();
            java.io.OutputStream os = socket.getOutputStream();
            StringBuilder seen = new StringBuilder();
            boolean sentUser = false, sentPass = false, ready = false;
            byte[] buffer = new byte[2048];
            int state = 0, verb = 0;
            while (telnetQueue == queue) {
                int n = 0;
                try {
                    n = in.read(buffer);
                    if (n < 0) break;
                } catch (java.net.SocketTimeoutException ignored) { }
                java.io.ByteArrayOutputStream text = new java.io.ByteArrayOutputStream();
                for (int i = 0; i < n; i++) {
                    int b = buffer[i] & 255;
                    if (state == 0) {
                        if (b == 255) state = 1;
                        else text.write(b);
                    } else if (state == 1) {
                        verb = b;
                        state = b >= 251 && b <= 254 ? 2 : 0;
                    } else {
                        if (verb == 253) os.write(new byte[]{(byte) 255, (byte) 252, (byte) b});
                        if (verb == 251) os.write(new byte[]{(byte) 255, (byte) 254, (byte) b});
                        state = 0;
                    }
                }
                if (text.size() > 0) {
                    seen.append(new String(text.toByteArray(), StandardCharsets.UTF_8));
                    if (seen.length() > 400) seen.delete(0, seen.length() - 400);
                    toPage("window.telnetOut&&telnetOut('" + Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP) + "')");
                }
                String tail = seen.toString();
                if (!ready) {
                    if (!sentUser && tail.contains("login:")) {
                        os.write((user + "\n").getBytes(StandardCharsets.UTF_8));
                        sentUser = true;
                        seen.setLength(0);
                    } else if (!sentPass && tail.contains("assword:")) {
                        os.write((pass + "\n").getBytes(StandardCharsets.UTF_8));
                        sentPass = true;
                        seen.setLength(0);
                    } else if (tail.contains("# ") || tail.contains("$ ")) ready = true;
                } else {
                    String line = queue.poll();
                    if (line != null) os.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                }
                os.flush();
            }
        } catch (Exception e) {
            toast("Telnet: " + e.getMessage());
        }
        if (telnetQueue == queue) {
            telnetQueue = null;
            toPage("window.telnetClosed&&telnetClosed()");
        }
    }

    private boolean isTv() {
        return getPackageName().endsWith(".tv");
    }

    /* remote control focus must be visible on a TV */
    private void highlight(View view) {
        view.setFocusable(true);
        GradientDrawable frame = new GradientDrawable();
        frame.setStroke(dp(3), 0xFFFFE600);
        frame.setCornerRadius(dp(10));
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, frame);
        view.setForeground(states);
    }

    private void startVlc() {
        if (currentUrl == null || vlcView != null) return;
        exoPlayer.stop();
        playerView.setVisibility(View.GONE);
        playerOverlay.setVisibility(View.GONE);
        web.setVisibility(View.GONE);
        vlc = newVlc();
        vlcPlayer = new org.videolan.libvlc.MediaPlayer(vlc);
        vlcView = new org.videolan.libvlc.util.VLCVideoLayout(this);
        vlcView.setBackgroundColor(Color.BLACK);
        root.addView(vlcView, new FrameLayout.LayoutParams(-1, -1));
        vlcPlayer.attachViews(vlcView, null, false, false);
        vlcPlayer.setEventListener(event -> {
            if (event.type == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) toast("This stream cannot be played");
        });
        playVlc(vlc, vlcPlayer, currentUrl, currentUser, currentPass);
        toast("Software decoder");
    }

    private void stopVlc() {
        if (vlcView == null) return;
        vlcPlayer.setEventListener(null);
        vlcPlayer.stop();
        vlcPlayer.detachViews();
        vlcPlayer.release();
        vlc.release();
        root.removeView(vlcView);
        vlcView = null;
        web.setVisibility(View.VISIBLE);
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (isTv()) {
            int k = e.getKeyCode();
            boolean down = e.getAction() == android.view.KeyEvent.ACTION_DOWN;
            String key = k == android.view.KeyEvent.KEYCODE_DPAD_UP ? "up"
                    : k == android.view.KeyEvent.KEYCODE_DPAD_DOWN ? "down"
                    : k == android.view.KeyEvent.KEYCODE_DPAD_LEFT ? "left"
                    : k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ? "right"
                    : k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER ? "ok" : null;
            if (key != null && web.getVisibility() == View.VISIBLE) {
                if (down) web.evaluateJavascript("window.tvKey && window.tvKey('" + key + "')", r -> {
                    if ("\"input\"".equals(r)) {
                        web.requestFocus();
                        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(web, 0);
                    }
                });
                return true;
            }
            if (key != null && playerView.getVisibility() == View.VISIBLE && playerOverlay.getVisibility() != View.VISIBLE) {
                if (down) {
                    toggleOverlay();
                    playerOverlay.requestFocus();
                }
                return true;
            }
            if (down && playerView.getVisibility() == View.VISIBLE) {
                if (k == android.view.KeyEvent.KEYCODE_CHANNEL_UP) { zapChannel(1); return true; }
                if (k == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN) { zapChannel(-1); return true; }
            }
        }
        return super.dispatchKeyEvent(e);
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
        public boolean isTv() { return MainActivity.this.isTv(); }

        @JavascriptInterface
        public void telnet(final String host, final String user, final String pass) {
            telnetClose();
            final java.util.concurrent.LinkedBlockingQueue<String> queue = new java.util.concurrent.LinkedBlockingQueue<>();
            telnetQueue = queue;
            new Thread(() -> runTelnet(host, user, pass, queue)).start();
        }

        @JavascriptInterface
        public void telnetSend(final String line) {
            if (telnetQueue != null) telnetQueue.offer(line);
        }

        @JavascriptInterface
        public void telnetClose() {
            telnetQueue = null;
            try { if (telnetSocket != null) telnetSocket.close(); } catch (Exception ignored) { }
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
                if (android.os.Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PomStream");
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
