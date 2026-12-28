package com.pom.stream;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Hosts the screen (assets/index.html) and does what a web page cannot: network, photos, player. */
public class MainActivity extends Activity {
    private WebView web;
    private VideoView player;
    private FrameLayout root;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private ToneGenerator tone;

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

        player = new VideoView(this);
        player.setVisibility(View.GONE);
        root.addView(player);

        setContentView(root);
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
        public void play(final String address, final String user, final String pass) {
            runOnUiThread(() -> {
                try {
                    Map<String, String> headers = new HashMap<>();
                    if (user != null && !user.isEmpty()) {
                        String key = Base64.encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                        headers.put("Authorization", "Basic " + key);
                    }
                    player.setVisibility(View.VISIBLE);
                    player.setVideoURI(Uri.parse(address), headers);
                    MediaController mc = new MediaController(MainActivity.this);
                    mc.setAnchorView(player);
                    player.setMediaController(mc);
                    player.setOnPreparedListener(mp -> player.start());
                    player.setOnErrorListener((mp, what, extra) -> {
                        toast("Playback error");
                        return true;
                    });
                    player.setOnCompletionListener(mp -> {
                        player.setVisibility(View.GONE);
                    });
                    player.requestFocus();
                } catch (Exception e) {
                    toast("Install VLC to watch");
                }
            });
        }

        @JavascriptInterface
        public void stopPlayer() {
            runOnUiThread(() -> {
                try {
                    if (player.isPlaying()) player.stopPlayback();
                    player.setVisibility(View.GONE);
                } catch (Exception e) {}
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

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
