package app.kharcha.tracker;

import android.app.Activity;
import android.app.StatusBarManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.provider.DocumentsContract;
import android.speech.tts.TextToSpeech;

import androidx.activity.result.ActivityResult;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Everything Kharcha needs from the phone that a web page can't do:
 * quick ways in (widget, tile, icon shortcuts, share), reading the words in a picture on the
 * phone itself, speaking an answer, and picking a contact or a backup file.
 */
@CapacitorPlugin(name = "Phone")
public class PhonePlugin extends Plugin {

    static final String VOICE = "app.kharcha.tracker.VOICE";
    static final String TYPE = "app.kharcha.tracker.TYPE";
    static final String CLOSE_DAY = "app.kharcha.tracker.CLOSE_DAY";
    static final String PREFS = "kharcha.widget";
    private static final long MAX_TEXT = 40L * 1024 * 1024;

    private JSObject pendingLaunch;
    private TextToSpeech tts;
    private boolean ttsReady = false;

    // ---------- how the app was opened ----------
    @Override
    public void load() {
        getBridge().getWebView().addJavascriptInterface(new Disk(new File(getContext().getFilesDir(), "kharcha-live.json")), "KharchaDisk");
        Intent i = getActivity().getIntent();
        // reopening from the recent-apps screen replays the old intent: ignore it
        if (i != null && (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) pendingLaunch = read(i);
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        JSObject o = read(intent);
        if (o == null) return;
        pendingLaunch = o;
        notifyListeners("launch", new JSObject());
    }

    private JSObject read(Intent i) {
        String a = i.getAction();
        if (a == null) return null;
        JSObject o = new JSObject();
        switch (a) {
            case VOICE: o.put("action", "voice"); return o;
            case TYPE: o.put("action", "type"); return o;
            case CLOSE_DAY: o.put("action", "close"); return o;
            case Intent.ACTION_PROCESS_TEXT: {
                CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
                if (t == null) return null;
                o.put("action", "text");
                o.put("text", t.toString());
                return o;
            }
            case Intent.ACTION_SEND: {
                String type = i.getType() == null ? "" : i.getType();
                if (type.startsWith("image/")) {
                    Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
                    if (u == null) return null;
                    o.put("action", "picture");
                    o.put("uri", u.toString());
                    return o;
                }
                CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (t == null) return null;
                o.put("action", "text");
                o.put("text", t.toString());
                return o;
            }
            default: return null;
        }
    }

    @PluginMethod
    public void takeLaunch(PluginCall call) {
        JSObject o = pendingLaunch == null ? new JSObject() : pendingLaunch;
        pendingLaunch = null;
        call.resolve(o);
    }

    /**
     * The safety copy of everything. Called straight from the page, which waits for the answer, so a save has
     * reached the disk before anything else happens. Written beside the old copy and then swapped in, so a
     * half-written file can never replace a good one.
     */
    static class Disk {
        private final File file;

        Disk(File file) {
            this.file = file;
        }

        @JavascriptInterface
        public synchronized boolean save(String text) {
            File next = new File(file.getPath() + ".new");
            try (FileOutputStream out = new FileOutputStream(next)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                Log.w("Kharcha", "live copy: " + e);
                return false;
            }
            return next.renameTo(file);
        }

        @JavascriptInterface
        public synchronized String load() {
            if (!file.exists()) return "";
            try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toString("UTF-8");
            } catch (Exception e) {
                Log.w("Kharcha", "live copy: " + e);
                return "";
            }
        }
    }

    // ---------- reading a picture ----------
    @PluginMethod
    public void readPicture(PluginCall call) {
        String uri = call.getString("uri");
        String base64 = call.getString("base64");
        getBridge().execute(() -> {
            File tmp = null;
            try {
                if (uri == null && base64 == null) {
                    call.reject("No picture");
                    return;
                }
                // Work on our own copy: the sharing app's permission can end while we're still reading
                tmp = File.createTempFile("pic", ".img", getContext().getCacheDir());
                try (FileOutputStream f = new FileOutputStream(tmp)) {
                    if (uri != null) copy(Uri.parse(uri), f);
                    else f.write(android.util.Base64.decode(base64, android.util.Base64.DEFAULT));
                }
                InputImage image = InputImage.fromFilePath(getContext(), Uri.fromFile(tmp));
                final File done = tmp;
                TextRecognizer reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                reader.process(image)
                    .addOnSuccessListener(text -> call.resolve(lines(text)))
                    .addOnFailureListener(e -> call.reject("Couldn't read that picture"))
                    .addOnCompleteListener(t -> {
                        reader.close();
                        if (done != null) done.delete();
                    });
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                Log.w("Kharcha", "picture: " + e);
                call.reject("Couldn't open that picture");
            }
        });
    }

    private void copy(Uri from, FileOutputStream to) throws Exception {
        try (InputStream in = getContext().getContentResolver().openInputStream(from)) {
            if (in == null) throw new Exception("empty");
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 40_000_000L) throw new Exception("too big");
                to.write(buf, 0, n);
            }
        }
    }

    private static JSObject lines(Text text) {
        JSArray out = new JSArray();
        for (Text.TextBlock b : text.getTextBlocks()) {
            for (Text.Line l : b.getLines()) {
                Rect r = l.getBoundingBox();
                JSObject o = new JSObject();
                o.put("text", l.getText());
                o.put("left", r == null ? 0 : r.left);
                o.put("top", r == null ? 0 : r.top);
                o.put("height", r == null ? 10 : r.height());
                out.put(o);
            }
        }
        JSObject r = new JSObject();
        r.put("lines", out);
        return r;
    }

    // ---------- speaking ----------
    @PluginMethod
    public void speak(PluginCall call) {
        String text = call.getString("text", "");
        String lang = call.getString("lang", "en-IN");
        if (tts != null && ttsReady) {
            say(text, lang);
            call.resolve();
            return;
        }
        if (tts != null) {
            call.resolve();
            return;
        }
        tts = new TextToSpeech(getContext(), status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) say(text, lang);
            else tts = null;
            call.resolve();
        });
    }

    private void say(String text, String lang) {
        int ok = tts.setLanguage(Locale.forLanguageTag(lang));
        if (ok == TextToSpeech.LANG_MISSING_DATA || ok == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.ENGLISH);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer");
    }

    @PluginMethod
    public void hush(PluginCall call) {
        if (tts != null && ttsReady) tts.stop();
        call.resolve();
    }

    // ---------- picking a phone number (no contacts permission needed) ----------
    @PluginMethod
    public void pickContact(PluginCall call) {
        try {
            startActivityForResult(call, new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), "contactPicked");
        } catch (Exception e) {
            call.reject("No contacts app found");
        }
    }

    @ActivityCallback
    private void contactPicked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject o = new JSObject();
        Uri u = result.getResultCode() == Activity.RESULT_OK && result.getData() != null ? result.getData().getData() : null;
        if (u != null) {
            String[] cols = { ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER };
            try (Cursor c = getContext().getContentResolver().query(u, cols, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    o.put("name", c.getString(0));
                    o.put("phone", c.getString(1));
                }
            } catch (Exception ignored) {
            }
        }
        call.resolve(o);
    }

    // ---------- picking a backup, starting in the folder where they are kept ----------
    @PluginMethod
    public void pickBackup(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        // some phones don't recognise .json files, so show everything
        i.setType("*/*");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents/Kharcha"));
        }
        try {
            startActivityForResult(call, i, "backupPicked");
        } catch (Exception e) {
            call.reject("No file picker found on this phone");
        }
    }

    @ActivityCallback
    private void backupPicked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        Uri u = result.getResultCode() == Activity.RESULT_OK && result.getData() != null ? result.getData().getData() : null;
        if (u == null) {
            call.resolve(new JSObject());
            return;
        }
        getBridge().execute(() -> {
            try (InputStream in = getContext().getContentResolver().openInputStream(u); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_TEXT) throw new Exception("too big");
                }
                JSObject o = new JSObject();
                o.put("text", out.toString("UTF-8"));
                call.resolve(o);
            } catch (Exception e) {
                call.reject("Couldn't open that file");
            }
        });
    }

    // ---------- widget and quick-settings tile ----------
    @PluginMethod
    public void updateWidget(PluginCall call) {
        SharedPreferences.Editor p = getContext().getSharedPreferences(PREFS, 0).edit();
        p.putBoolean("hide", Boolean.TRUE.equals(call.getBoolean("hide", false)));
        p.putString("value", call.getString("value", ""));
        p.putString("target", call.getString("target", ""));
        p.putString("end", call.getString("end", ""));
        p.putFloat("remaining", call.getFloat("remaining", 0f));
        p.putInt("percent", call.getInt("percent", 0));
        p.apply();
        GoalWidget.refresh(getContext());
        call.resolve();
    }

    @PluginMethod
    public void addWidget(PluginCall call) {
        JSObject r = new JSObject();
        boolean asked = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AppWidgetManager m = AppWidgetManager.getInstance(getContext());
            if (m.isRequestPinAppWidgetSupported()) asked = m.requestPinAppWidget(new ComponentName(getContext(), GoalWidget.class), null, null);
        }
        r.put("asked", asked);
        call.resolve(r);
    }

    @PluginMethod
    public void addTile(PluginCall call) {
        JSObject r = new JSObject();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            StatusBarManager m = getContext().getSystemService(StatusBarManager.class);
            getActivity().runOnUiThread(() -> m.requestAddTileService(
                new ComponentName(getContext(), VoiceTile.class),
                "Kharcha mic",
                Icon.createWithResource(getContext(), R.drawable.ic_mic),
                getContext().getMainExecutor(),
                code -> {
                    r.put("asked", true);
                    r.put("added", code == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || code == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED);
                    call.resolve(r);
                }
            ));
        } else {
            r.put("asked", false);
            call.resolve(r);
        }
    }

    @Override
    protected void handleOnDestroy() {
        if (tts != null) {
            tts.shutdown();
            tts = null;
            ttsReady = false;
        }
        super.handleOnDestroy();
    }
}
