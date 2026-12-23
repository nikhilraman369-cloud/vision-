package ai.nexus.app.device;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import android.util.Log;
import java.util.ArrayList;
import java.util.Collections;

/**
 * A speech recogniser that "hears" a script: one more word every so often, the way a real one streams partial results.
 * It runs in a process of its own (and in Java, because Kotlin's library is only in the app that is being tested).
 */
public class FakeEars extends RecognitionService {
    static final String TAG = "FakeEars";
    private static volatile String text = "";
    private static volatile long gap = 330;
    private static volatile long lead = 250;

    /** What to say next, sent by the test. */
    public static class Script extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            text = i.getStringExtra("text");
            gap = i.getLongExtra("gap", 330);
            lead = i.getLongExtra("lead", 250);
            setResultCode(7);
        }
    }

    private interface Say { void to(Callback cb) throws RemoteException; }

    private final Handler h = new Handler(Looper.getMainLooper());
    private String said = "";

    private static void send(Callback cb, Say s) { try { s.to(cb); } catch (RemoteException | RuntimeException e) { Log.w(TAG, "nobody listens: " + e); } }

    private static Bundle bundle(String s) {
        Bundle b = new Bundle();
        b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Collections.singletonList(s)));
        return b;
    }

    @Override protected void onStartListening(Intent intent, Callback cb) {
        h.removeCallbacksAndMessages(null);
        final String[] w = text.trim().isEmpty() ? new String[0] : text.trim().split(" ");
        text = "";
        said = "";
        Log.i(TAG, "listening, " + w.length + " words to say");
        send(cb, c -> c.readyForSpeech(new Bundle()));
        long t = lead;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(w[i]);
            final String so = sb.toString();
            h.postDelayed(() -> { said = so; Log.i(TAG, "heard: " + so); send(cb, c -> c.partialResults(bundle(so))); }, t);
            t += gap;
        }
        final long quiet = SystemClock.uptimeMillis() + t - gap + 120;
        final boolean any = w.length > 0;
        h.post(new Runnable() {
            @Override public void run() {
                boolean loud = any && SystemClock.uptimeMillis() < quiet;
                send(cb, c -> c.rmsChanged(loud ? 8f : -2f));
                h.postDelayed(this, 50);
            }
        });
        if (any) h.postDelayed(() -> finish(cb), t - gap + 900);
        else h.postDelayed(() -> { h.removeCallbacksAndMessages(null); Log.i(TAG, "nobody spoke"); send(cb, c -> c.error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)); }, 5000);
    }

    private void finish(Callback cb) {
        h.removeCallbacksAndMessages(null);
        final String s = said;
        if (s.isEmpty()) send(cb, c -> c.error(SpeechRecognizer.ERROR_NO_MATCH)); else send(cb, c -> c.results(bundle(s)));
    }

    @Override protected void onStopListening(Callback cb) { Log.i(TAG, "asked to finish"); finish(cb); }

    @Override protected void onCancel(Callback cb) { Log.i(TAG, "cancelled"); h.removeCallbacksAndMessages(null); }
}
