package com.nikhil.forge;

import android.app.Activity;
import android.content.ComponentName;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.provider.Settings;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.json.JSONObject;
import android.content.ContentValues;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.ToneGenerator;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.content.Context;
import android.database.Cursor;
import android.media.AudioManager;
import android.view.KeyEvent;
import java.nio.charset.StandardCharsets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** FORGE: the web app runs from the APK's assets, served on https://forge.app/ so storage and YouTube embeds work. */
public class MainActivity extends Activity {
    private static final String HOST = "forge.app";
    private static final int PICK_FILE = 41;
    private WebView web;
    private FrameLayout root;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCb;
    private ValueCallback<Uri[]> fileCb;
    private WebChromeClient chrome;
    private ToneGenerator tone;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF141317);
        getWindow().setNavigationBarColor(0xFF141317);
        root = new FrameLayout(this);
        web = new WebView(this);
        web.setBackgroundColor(0xFF141317);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        web.addJavascriptInterface(new Bridge(), "ForgeAndroid");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String p = u.getPath();
                if (p == null || p.equals("/")) p = "/index.html";
                try {
                    InputStream in = getAssets().open(p.substring(1));
                    String mime = p.endsWith(".html") ? "text/html" : p.endsWith(".js") ? "application/javascript" : "application/octet-stream";
                    return new WebResourceResponse(mime, "utf-8", in);
                } catch (IOException e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new java.util.HashMap<String, String>(), null);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });

        chrome = new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    startActivityForResult(params.createIntent(), PICK_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (fullscreen != null) { cb.onCustomViewHidden(); return; }
                fullscreen = view;
                fullscreenCb = cb;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                web.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (fullscreen == null) return;
                root.removeView(fullscreen);
                fullscreen = null;
                web.setVisibility(View.VISIBLE);
                if (fullscreenCb != null) fullscreenCb.onCustomViewHidden();
            }
        };
        web.setWebChromeClient(chrome);

        if (state != null) web.restoreState(state);
        else web.loadUrl("https://" + HOST + "/index.html");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == PICK_FILE && fileCb != null) {
            fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCb = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (fullscreen != null) { chrome.onHideCustomView(); return; }
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onPause() { super.onPause(); web.onPause(); }

    @Override
    protected void onResume() { super.onResume(); web.onResume(); }

    private static String readFile(File f) {
        try {
            if (!f.exists()) return null;
            byte[] b = new byte[(int) f.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int off = 0; while (off < b.length) { int n = in.read(b, off, b.length - off); if (n < 0) break; off += n; } }
            return new String(b, StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    @Override
    protected void onStop() { super.onStop(); web.evaluateJavascript("try{DB.flush()}catch(e){}", null); }

    /** Methods callable from the web app as window.ForgeAndroid.* */
    private class Bridge {
        @JavascriptInterface
        public boolean saveFile(String name, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) return false;
                    try (OutputStream os = getContentResolver().openOutputStream(uri)) { os.write(bytes); }
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    try (FileOutputStream os = new FileOutputStream(new File(dir, name))) { os.write(bytes); }
                }
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** The app's whole database, stored as one JSON file in the app's private storage. */
        @JavascriptInterface
        public synchronized void saveData(String json) {
            try {
                File dir = getFilesDir();
                File tmp = new File(dir, "forge-db.tmp"), f = new File(dir, "forge-db.json"), bak = new File(dir, "forge-db.bak");
                try (FileOutputStream os = new FileOutputStream(tmp)) { os.write(json.getBytes(StandardCharsets.UTF_8)); os.getFD().sync(); }
                if (f.exists()) { bak.delete(); f.renameTo(bak); }
                tmp.renameTo(f);
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public synchronized String loadData() {
            String s = readFile(new File(getFilesDir(), "forge-db.json"));
            if (s == null || s.isEmpty()) s = readFile(new File(getFilesDir(), "forge-db.bak"));
            return s;
        }

        /** Work/rest alarms: tone on the alarm stream (doesn't stop your music) + vibration. */
        @JavascriptInterface
        public void alarm(String kind, boolean sound, boolean vibrate) {
            if (vibrate) {
                Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                long[] p = "go".equals(kind) ? new long[]{0, 350} : "stop".equals(kind) ? new long[]{0, 250, 150, 250, 150, 250} : new long[]{0, 450, 200, 450};
                try { if (v != null) v.vibrate(VibrationEffect.createWaveform(p, -1), new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); } catch (Exception ignored) { }
            }
            if (sound) {
                try {
                    if (tone == null) tone = new ToneGenerator(android.media.AudioManager.STREAM_ALARM, 85);
                    int t = "go".equals(kind) ? ToneGenerator.TONE_PROP_BEEP2 : "stop".equals(kind) ? ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD : ToneGenerator.TONE_PROP_ACK;
                    tone.startTone(t, "go".equals(kind) ? 400 : 700);
                } catch (Exception ignored) { }
            }
        }

        /** Full copy of the app data, kept in the app's private files (survives restarts). */
        @JavascriptInterface
        public void saveSnapshot(String json) {
            try {
                File tmp = new File(getFilesDir(), "forge-snapshot.tmp");
                try (FileOutputStream os = new FileOutputStream(tmp)) { os.write(json.getBytes(StandardCharsets.UTF_8)); }
                tmp.renameTo(new File(getFilesDir(), "forge-snapshot.json"));
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public String loadSnapshot() {
            try {
                File f = new File(getFilesDir(), "forge-snapshot.json");
                if (!f.exists()) return null;
                byte[] b = new byte[(int) f.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int off = 0; while (off < b.length) { int n = in.read(b, off, b.length - off); if (n < 0) break; off += n; } }
                return new String(b, StandardCharsets.UTF_8);
            } catch (Exception e) { return null; }
        }

        /** Backup file in Downloads/FORGE-backup.json (replaced each time; survives uninstall). */
        @JavascriptInterface
        public boolean saveBackupFile(String json) {
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            String name = "TheLastRide-backup.json";
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    Uri uri = null;
                    try (Cursor c = getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{MediaStore.MediaColumns._ID},
                            MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{name}, null)) {
                        if (c != null && c.moveToFirst()) uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(c.getLong(0)));
                    }
                    if (uri == null) {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                        cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                        uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    }
                    if (uri == null) return false;
                    try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) { os.write(bytes); }
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    try (FileOutputStream os = new FileOutputStream(new File(dir, name))) { os.write(bytes); }
                }
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** Control the music app that is playing (YouTube Music): prev / playpause / next */
        @JavascriptInterface
        public void media(String cmd) {
            int code = "next".equals(cmd) ? KeyEvent.KEYCODE_MEDIA_NEXT : "prev".equals(cmd) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        }

        @JavascriptInterface
        public void openUrl(String url) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
        }

        /* ---------- Music: read + control whatever is playing (YouTube Music, Spotify...) ---------- */
        private String artKey = null, artData = "";

        private MediaController controller() {
            try {
                MediaSessionManager m = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
                List<MediaController> list = m.getActiveSessions(new ComponentName(MainActivity.this, MusicListener.class));
                if (list == null || list.isEmpty()) return null;
                for (MediaController c : list) {
                    PlaybackState st = c.getPlaybackState();
                    if (st != null && st.getState() == PlaybackState.STATE_PLAYING) return c;
                }
                return list.get(0);
            } catch (SecurityException e) { return null; }
        }

        private boolean hasAccess() {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(getPackageName());
        }

        @JavascriptInterface
        public String musicState() {
            JSONObject o = new JSONObject();
            try {
                boolean access = hasAccess();
                o.put("access", access);
                MediaController c = access ? controller() : null;
                o.put("has", c != null);
                if (c == null) return o.toString();
                o.put("app", c.getPackageName());
                PlaybackState st = c.getPlaybackState();
                boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
                o.put("playing", playing);
                MediaMetadata md = c.getMetadata();
                long dur = 0;
                if (md != null) {
                    String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                    String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                    if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
                    o.put("title", title == null ? "" : title);
                    o.put("artist", artist == null ? "" : artist);
                    dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    String key = title + "|" + artist;
                    if (!key.equals(artKey)) {
                        artKey = key; artData = "";
                        Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                        if (b != null) {
                            Bitmap sm = Bitmap.createScaledBitmap(b, 192, Math.max(1, 192 * b.getHeight() / Math.max(1, b.getWidth())), true);
                            ByteArrayOutputStream bo = new ByteArrayOutputStream();
                            sm.compress(Bitmap.CompressFormat.JPEG, 85, bo);
                            artData = "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
                        }
                    }
                    o.put("art", artData);
                }
                long pos = 0;
                if (st != null) {
                    pos = st.getPosition();
                    if (playing && st.getLastPositionUpdateTime() > 0)
                        pos += (long) ((android.os.SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
                }
                o.put("pos", Math.max(0, dur > 0 ? Math.min(pos, dur) : pos));
                o.put("dur", Math.max(0, dur));
            } catch (Exception e) { }
            return o.toString();
        }

        @JavascriptInterface
        public void musicCmd(String cmd, double arg) {
            MediaController c = hasAccess() ? controller() : null;
            if (c == null) { media(cmd); return; }
            MediaController.TransportControls t = c.getTransportControls();
            PlaybackState st = c.getPlaybackState();
            if ("next".equals(cmd)) t.skipToNext();
            else if ("prev".equals(cmd)) t.skipToPrevious();
            else if ("seek".equals(cmd)) t.seekTo((long) arg);
            else if (st != null && st.getState() == PlaybackState.STATE_PLAYING) t.pause();
            else t.play();
        }

        @JavascriptInterface
        public void musicAccess() {
            try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
            catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } }
        }

        /** Start a saved playlist: first try to start it inside the music app without leaving, else open the music app. */
        @JavascriptInterface
        public String playPlaylist(String url) {
            Uri u = Uri.parse(url);
            String host = u.getHost() == null ? "" : u.getHost();
            String pkg = host.contains("spotify") ? "com.spotify.music" : "com.google.android.apps.youtube.music";
            try {
                MediaController c = hasAccess() ? controller() : null;
                if (c != null && pkg.equals(c.getPackageName())) {
                    PlaybackState st = c.getPlaybackState();
                    if (st != null && (st.getActions() & PlaybackState.ACTION_PLAY_FROM_URI) != 0) {
                        c.getTransportControls().playFromUri(u, null);
                        return "inapp";
                    }
                }
            } catch (Exception ignored) { }
            Intent i = new Intent(Intent.ACTION_VIEW, u);
            i.setPackage(pkg);
            try { startActivity(i); return "opened"; }
            catch (Exception e) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); return "opened"; } catch (Exception e2) { return "fail"; }
            }
        }

        @JavascriptInterface
        public void keepOn(final boolean on) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            });
        }
    }
}
