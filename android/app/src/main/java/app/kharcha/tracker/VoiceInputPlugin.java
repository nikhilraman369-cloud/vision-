package app.kharcha.tracker;

import android.Manifest;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.util.ArrayList;

/**
 * Continuous speech-to-text on top of Android's SpeechRecognizer.
 * Unlike the stock dialog it keeps listening through pauses: every time the
 * recognizer finalises a phrase we emit it and immediately start again, until
 * the user taps Done. Events: partial {text}, final {text}, level {level}, error {code, message}.
 */
@CapacitorPlugin(
    name = "VoiceInput",
    permissions = { @Permission(alias = "microphone", strings = { Manifest.permission.RECORD_AUDIO }) }
)
public class VoiceInputPlugin extends Plugin {

    private SpeechRecognizer recognizer;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean active = false;
    private String lang = "en-IN";
    private ArrayList<String> hints = new ArrayList<>();
    private String lastPartial = "";
    private PluginCall pendingStop;
    private long lastLevelAt = 0;
    private int consecutiveErrors = 0;

    @PluginMethod
    public void available(PluginCall call) {
        JSObject r = new JSObject();
        r.put("available", SpeechRecognizer.isRecognitionAvailable(getContext()));
        call.resolve(r);
    }

    @PluginMethod
    public void requestPermission(PluginCall call) {
        if (getPermissionState("microphone") == PermissionState.GRANTED) {
            JSObject r = new JSObject();
            r.put("granted", true);
            call.resolve(r);
        } else {
            requestPermissionForAlias("microphone", call, "micPermissionCallback");
        }
    }

    @PermissionCallback
    private void micPermissionCallback(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", getPermissionState("microphone") == PermissionState.GRANTED);
        call.resolve(r);
    }

    @PluginMethod
    public void start(PluginCall call) {
        lang = call.getString("lang", "en-IN");
        hints = new ArrayList<>();
        JSArray h = call.getArray("hints", new JSArray());
        for (int i = 0; i < h.length(); i++) {
            String s = h.optString(i, null);
            if (s != null && !s.isEmpty()) hints.add(s);
        }
        lastPartial = "";
        consecutiveErrors = 0;
        active = true;
        main.post(() -> {
            destroyRecognizer();
            listenNow();
            call.resolve();
        });
    }

    @PluginMethod
    public void stop(PluginCall call) {
        active = false;
        main.post(() -> {
            if (recognizer == null) {
                resolveStop(call, lastPartial, false);
                return;
            }
            pendingStop = call;
            try {
                recognizer.stopListening();
            } catch (Exception ignored) {
            }
            // If the recognizer doesn't deliver a final result quickly, use what we have.
            main.postDelayed(() -> {
                if (pendingStop == call) {
                    pendingStop = null;
                    resolveStop(call, lastPartial, false);
                    destroyRecognizer();
                }
            }, lastPartial.isEmpty() ? 700 : 1600);
        });
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        active = false;
        main.post(() -> {
            destroyRecognizer();
            call.resolve();
        });
    }

    /** delivered = this text already went out as a "final" event */
    private void resolveStop(PluginCall call, String text, boolean delivered) {
        JSObject r = new JSObject();
        r.put("text", text == null ? "" : text);
        r.put("delivered", delivered);
        call.resolve(r);
    }

    private Intent buildIntent() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        i.putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", new String[] { lang });
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        // several guesses: the app keeps the one that makes sense as money entries
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getContext().getPackageName());
        // Ask for long pauses before the recognizer decides we're done talking.
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 6000L);
        i.putExtra("android.speech.extra.DICTATION_MODE", true);
        if (!hints.isEmpty()) {
            // Biasing toward names / app words (Android 13+, ignored elsewhere)
            i.putStringArrayListExtra("android.speech.extra.BIASING_STRINGS", hints);
        }
        return i;
    }

    private void listenNow() {
        if (!active) return;
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
            recognizer.setRecognitionListener(listener);
        }
        try {
            recognizer.startListening(buildIntent());
        } catch (Exception e) {
            emitError(-1, "Couldn't start the microphone");
        }
    }

    private void restartSoon(long delay) {
        if (!active) return;
        main.postDelayed(this::listenNow, delay);
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) {
            }
            recognizer = null;
        }
    }

    private void emitError(int code, String message) {
        JSObject e = new JSObject();
        e.put("code", code);
        e.put("message", message);
        notifyListeners("error", e);
    }

    private static String firstResult(Bundle b) {
        if (b == null) return "";
        ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list != null && !list.isEmpty() && list.get(0) != null ? list.get(0) : "";
    }

    private static JSArray allResults(Bundle b) {
        JSArray out = new JSArray();
        ArrayList<String> list = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (list != null) for (String s : list) if (s != null && !s.isEmpty()) out.put(s);
        return out;
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override
        public void onReadyForSpeech(Bundle params) {}

        @Override
        public void onBeginningOfSpeech() {}

        @Override
        public void onRmsChanged(float rmsdB) {
            long now = System.currentTimeMillis();
            if (now - lastLevelAt < 60) return;
            lastLevelAt = now;
            float level = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
            JSObject o = new JSObject();
            o.put("level", level);
            notifyListeners("level", o);
        }

        @Override
        public void onBufferReceived(byte[] buffer) {}

        @Override
        public void onEndOfSpeech() {}

        @Override
        public void onError(int error) {
            if (pendingStop != null) {
                PluginCall c = pendingStop;
                pendingStop = null;
                resolveStop(c, lastPartial, false);
                destroyRecognizer();
                return;
            }
            if (!active) return;
            switch (error) {
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                    // silence – just keep listening
                    if (!lastPartial.isEmpty()) {
                        JSObject f = new JSObject();
                        f.put("text", lastPartial);
                        notifyListeners("final", f);
                        lastPartial = "";
                    }
                    restartSoon(80);
                    break;
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                case SpeechRecognizer.ERROR_CLIENT:
                    destroyRecognizer();
                    restartSoon(300);
                    break;
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    active = false;
                    emitError(error, "Microphone permission denied");
                    break;
                case SpeechRecognizer.ERROR_NETWORK:
                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                case SpeechRecognizer.ERROR_SERVER:
                    consecutiveErrors++;
                    if (consecutiveErrors > 3) {
                        active = false;
                        emitError(error, "Speech service needs internet (or download offline English in Google settings)");
                    } else {
                        destroyRecognizer();
                        restartSoon(600);
                    }
                    break;
                default:
                    consecutiveErrors++;
                    if (consecutiveErrors > 4) {
                        active = false;
                        emitError(error, "Speech recognizer error " + error);
                    } else {
                        destroyRecognizer();
                        restartSoon(400);
                    }
            }
        }

        @Override
        public void onResults(Bundle results) {
            String text = firstResult(results);
            if (text.isEmpty()) text = lastPartial;
            lastPartial = "";
            consecutiveErrors = 0;
            if (!text.isEmpty()) {
                JSObject f = new JSObject();
                f.put("text", text);
                f.put("guesses", allResults(results));
                notifyListeners("final", f);
            }
            if (pendingStop != null) {
                PluginCall c = pendingStop;
                pendingStop = null;
                resolveStop(c, text, !text.isEmpty());
                destroyRecognizer();
                return;
            }
            restartSoon(60);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            String text = firstResult(partialResults);
            if (text.isEmpty()) return;
            lastPartial = text;
            JSObject p = new JSObject();
            p.put("text", text);
            notifyListeners("partial", p);
        }

        @Override
        public void onEvent(int eventType, Bundle params) {}
    };

    @Override
    protected void handleOnDestroy() {
        active = false;
        destroyRecognizer();
        super.handleOnDestroy();
    }
}
