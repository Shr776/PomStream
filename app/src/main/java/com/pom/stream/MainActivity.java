package com.pom.stream;

import android.app.Activity;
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
    private TextView playerTitle;
    private LibVLC libVLC;
    private MediaPlayer vlcPlayer;
    private FrameLayout root;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private ToneGenerator tone;
    private Handler handler = new Handler();
    private Runnable hideOverlayRunnable;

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

        // OSD overlay (simple)
        playerOverlay = new FrameLayout(this);
        playerOverlay.setVisibility(View.GONE);
        playerOverlay.setBackgroundColor(Color.TRANSPARENT);

        playerTitle = new TextView(this);
        playerTitle.setTextColor(Color.WHITE);
        playerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        playerTitle.setPadding(40, 40, 40, 40);
        playerTitle.setBackgroundColor(0xAA000000);

        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP);
        playerOverlay.addView(playerTitle, titleLp);

        playerOverlay.setOnClickListener(v -> {
            playerOverlay.setVisibility(View.GONE);
            if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
        });

        root.addView(playerOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        ArrayList<String> args = new ArrayList<>();
        args.add("-vvv");
        libVLC = new LibVLC(this, args);
        vlcPlayer = new MediaPlayer(libVLC);

        setContentView(root);
    }

    private void showOverlay(String title) {
        playerTitle.setText(title);
        playerOverlay.setVisibility(View.VISIBLE);
        if (hideOverlayRunnable != null) handler.removeCallbacks(hideOverlayRunnable);
        hideOverlayRunnable = () -> playerOverlay.setVisibility(View.GONE);
        handler.postDelayed(hideOverlayRunnable, 3000);
    }

    private void stopPlayer() {
        try {
            vlcPlayer.stop();
            vlcPlayer.detachViews();
        } catch (Exception e) {}
        vlcLayout.setVisibility(View.GONE);
        playerOverlay.setVisibility(View.GONE);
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
                boolean ok = false;
                String data = "";
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(15000);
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
                    } else {
                        data = text("HTTP " + c.getResponseCode());
                    }
                    c.disconnect();
                } catch (Exception e) {
                    data = text(e.getClass().getSimpleName());
                }
                final String js = "window.pomReply(" + id + "," + ok + ",'" + data + "')";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            });
        }

        private String text(String s) {
            return Base64.encodeToString(s.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        }

        @JavascriptInterface
        public void play(final String address, final String user, final String pass, final String title) {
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
                    showOverlay(title != null ? title : "Streaming...");
                } catch (Exception e) {
                    toast("Play error: " + e.getMessage());
                    web.setVisibility(View.VISIBLE);
                    vlcLayout.setVisibility(View.GONE);
                }
            });
        }

        @JavascriptInterface
        public void stopPlayer() {
            runOnUiThread(() -> stopPlayer());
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
                } else {
                    runOnUiThread(() -> toast("Saved in Pictures/PomStream"));
                }
            } catch (Exception e) {
                runOnUiThread(() -> toast("Could not save the picture"));
            }
        }

        @JavascriptInterface
        public void beep(int ms) {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, ms);
        }
    }

    @Override
    public void onBackPressed() {
        if (vlcLayout.getVisibility() == View.VISIBLE) {
            stopPlayer();
        } else {
            super.onBackPressed();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
