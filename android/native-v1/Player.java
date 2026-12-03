package com.nikhil.forge;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;

/**
 * The workout player. Every set runs on timers:
 * GET READY (countdown) → WORK (countdown: "do 10 reps in 0:45") → alarm → REST (countdown) → alarm → next set …
 * State is saved in the data file, so a workout survives the app being closed.
 */
final class Player {
    private final MainActivity act;
    private final Store st;
    private final Handler h = new Handler(Looper.getMainLooper());
    private JSONObject a; // active workout
    private RingView ring;
    private TextView clock, timerHint;
    private ToneGenerator tone;
    private int lastTick = -1;
    private boolean visible;

    Player(MainActivity act, Store st) { this.act = act; this.st = st; }

    boolean hasActive() { return st.data.optJSONObject("active") != null; }
    String activeName() { JSONObject x = st.data.optJSONObject("active"); return x == null ? "" : x.optString("title"); }

    /* ======================= start / state ======================= */
    void start(String part, JSONObject tpl) {
        try {
            a = new JSONObject();
            a.put("part", part); a.put("tplId", tpl.optString("id")); a.put("name", tpl.optString("name"));
            a.put("title", ("A".equals(part) ? "Part A · " : "Part B · ") + tpl.optString("name"));
            a.put("date", LocalDate.now().toString()); a.put("start", System.currentTimeMillis());
            JSONArray exs = new JSONArray(), items = tpl.optJSONArray("items");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                String id = it.optString("ex");
                int sets = it.optInt("sets", 3), lo = it.optInt("lo"), hi = it.optInt("hi");
                Object[] sg = st.suggest(id, sets, lo, hi);
                double[][] per = (double[][]) sg[0];
                JSONArray plan = new JSONArray();
                for (double[] p : per) plan.put(new JSONArray().put(p[0]).put((int) p[1]));
                JSONObject e = new JSONObject();
                e.put("ex", id); e.put("sets", sets); e.put("lo", lo); e.put("hi", hi); e.put("rest", it.optInt("rest", 60));
                e.put("msg", sg[1]); e.put("plan", plan); e.put("done", new JSONArray()); e.put("skipped", false);
                exs.put(e);
            }
            a.put("exercises", exs);
            a.put("idx", 0);
            st.data.put("active", a);
            enterReady(true);
        } catch (JSONException ignored) { }
        open();
    }
    void open() {
        a = st.data.optJSONObject("active");
        if (a == null) return;
        visible = true;
        act.keepScreenOn(true);
        render();
        h.removeCallbacks(tick);
        h.post(tick);
    }
    /** Leave the workout screen but keep the timers (and alarms) running. */
    void hide() { visible = false; ring = null; clock = null; }
    boolean isVisible() { return visible; }
    private void stop() { visible = false; h.removeCallbacks(tick); a = null; ring = null; clock = null; act.keepScreenOn(false); }

    private JSONArray exs() { return a.optJSONArray("exercises"); }
    private JSONObject cur() { return exs().optJSONObject(a.optInt("idx")); }
    private int setIdx(JSONObject e) { return e.optJSONArray("done").length(); }
    private String phase() { return a.optString("phase", "ready"); }
    private long now() { return System.currentTimeMillis(); }
    private long left() { return a.optBoolean("paused") ? a.optLong("left") : a.optLong("end") - now(); }
    private void persist() { st.save(); }

    private int workSecs(JSONObject e) {
        String t = st.ex(e.optString("ex")).optString("t");
        JSONArray plan = e.optJSONArray("plan");
        int si = Math.min(setIdx(e), plan.length() - 1);
        int reps = plan.optJSONArray(si).optInt(1, e.optInt("lo"));
        if ("s".equals(t)) return Math.max(5, reps);
        return Math.max(20, reps * st.settings().optInt("secPerRep", 4) + 5);
    }
    private void setPhase(String p, long ms) {
        try { a.put("phase", p); a.put("total", ms); a.put("end", now() + ms); a.put("paused", false); a.put("left", ms); } catch (JSONException ignored) { }
        lastTick = -1;
        persist();
    }
    private void enterReady(boolean newExercise) {
        boolean auto = st.settings().optBoolean("autoNext", true);
        setPhase("ready", (newExercise ? 15 : 5) * 1000L);
        if (!auto) try { a.put("paused", true); a.put("left", a.optLong("total")); a.put("waiting", true); } catch (JSONException ignored) { }
        else try { a.put("waiting", false); } catch (JSONException ignored) { }
    }
    private void enterWork() {
        JSONObject e = cur(); if (e == null) return;
        setPhase("work", workSecs(e) * 1000L);
        try { a.put("workStart", now()); a.put("waiting", false); } catch (JSONException ignored) { }
        alarm(1);
        persist();
        if (visible) render();
    }
    /** End the work phase: log the set, then rest (or finish). */
    private void finishWork(boolean early) {
        JSONObject e = cur(); if (e == null) return;
        try {
            String t = st.ex(e.optString("ex")).optString("t");
            JSONArray plan = e.optJSONArray("plan");
            int si = setIdx(e);
            JSONArray p = plan.optJSONArray(Math.min(si, plan.length() - 1));
            int r = p.optInt(1);
            if ("s".equals(t) && early) r = (int) Math.max(1, (now() - a.optLong("workStart", now())) / 1000);
            e.optJSONArray("done").put(new JSONObject().put("w", p.optDouble(0, 0)).put("r", r));
            a.put("lastEx", a.optInt("idx")); a.put("lastSet", si);
            alarm(2);
            int rest = e.optInt("rest", 60);
            if (setIdx(e) >= e.optInt("sets")) {
                int nx = nextOpen();
                if (nx < 0) { setPhase("done", 0); if (visible) render(); return; }
                a.put("idx", nx); a.put("newEx", true);
            } else a.put("newEx", false);
            setPhase("rest", rest * 1000L);
        } catch (JSONException ignored) { }
        if (visible) render();
    }
    private void finishRest() {
        alarm(3);
        enterReady(a.optBoolean("newEx"));
        if (visible) render();
    }
    private int nextOpen() {
        int n = exs().length(), idx = a.optInt("idx");
        for (int j = 1; j <= n; j++) {
            int i = (idx + j) % n; JSONObject e = exs().optJSONObject(i);
            if (!e.optBoolean("skipped") && setIdx(e) < e.optInt("sets")) return i;
        }
        return -1;
    }

    /* ======================= ticking & alarms ======================= */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (a == null) return;
            String ph = phase();
            if (!"done".equals(ph) && !a.optBoolean("paused")) {
                long l = left();
                int sec = (int) Math.ceil(l / 1000.0);
                if (sec <= 3 && sec >= 1 && sec != lastTick && !"work".equals(ph)) { lastTick = sec; beep(ToneGenerator.TONE_PROP_BEEP, 80); }
                if (l <= 0) {
                    if ("ready".equals(ph)) enterWork();
                    else if ("work".equals(ph)) finishWork(false);
                    else if ("rest".equals(ph)) finishRest();
                }
            }
            if (visible) updateClock();
            h.postDelayed(this, 200);
        }
    };
    private void updateClock() {
        if (ring == null || a == null) return;
        String ph = phase();
        long total = Math.max(1, a.optLong("total")), l = Math.max(0, left());
        float v = (float) l / total;
        String t = MainActivity.fmtDur((int) Math.ceil(l / 1000.0));
        String top = "ready".equals(ph) ? (a.optBoolean("waiting") ? "TAP START" : "GET READY") : "work".equals(ph) ? "GO" : "rest".equals(ph) ? "REST" : "";
        if (a.optBoolean("paused") && !a.optBoolean("waiting")) top = "PAUSED";
        int col = "ready".equals(ph) ? UI.BLUE : "work".equals(ph) ? UI.ACCENT : UI.GOOD;
        ring.set(v, t, top, "of " + MainActivity.fmtDur((int) (total / 1000)), col);
        if (clock != null) clock.setText(MainActivity.fmtDur((int) ((now() - a.optLong("start")) / 1000)));
    }
    private void alarm(int kind) {
        JSONObject s = st.settings();
        if (s.optBoolean("vibrate", true)) {
            Vibrator v = (Vibrator) act.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                long[] p = kind == 1 ? new long[]{0, 350} : kind == 2 ? new long[]{0, 250, 150, 250, 150, 250} : new long[]{0, 450, 200, 450};
                try { v.vibrate(VibrationEffect.createWaveform(p, -1), new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()); } catch (Exception ignored) { }
            }
        }
        if (kind == 1) beep(ToneGenerator.TONE_PROP_BEEP2, 400);
        else if (kind == 2) { beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700); }
        else beep(ToneGenerator.TONE_PROP_ACK, 600);
    }
    private void beep(int t, int ms) {
        if (!st.settings().optBoolean("sound", true)) return;
        try { if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_ALARM, 85); tone.startTone(t, ms); } catch (Exception ignored) { }
    }

    /* ======================= controls ======================= */
    private void togglePause() {
        try {
            if (a.optBoolean("paused")) { a.put("end", now() + a.optLong("left")); a.put("paused", false); a.put("waiting", false); }
            else { a.put("left", left()); a.put("paused", true); }
        } catch (JSONException ignored) { }
        persist(); render();
    }
    private void addTime(int sec) {
        try {
            if (a.optBoolean("paused")) a.put("left", a.optLong("left") + sec * 1000L); else a.put("end", a.optLong("end") + sec * 1000L);
            a.put("total", a.optLong("total") + sec * 1000L);
        } catch (JSONException ignored) { }
        persist(); updateClock();
    }
    private void adjustLogged(double dw, int dr) {
        JSONObject e = exs().optJSONObject(a.optInt("lastEx")); if (e == null) return;
        JSONObject z = e.optJSONArray("done").optJSONObject(a.optInt("lastSet")); if (z == null) return;
        try {
            z.put("w", Math.max(0, z.optDouble("w") + dw)); z.put("r", Math.max(0, z.optInt("r") + dr));
            if (dw != 0) { JSONArray plan = e.optJSONArray("plan"); for (int i = a.optInt("lastSet") + 1; i < plan.length(); i++) plan.optJSONArray(i).put(0, z.optDouble("w")); }
        } catch (JSONException ignored) { }
        persist(); render();
    }
    private void adjustPlanWeight(double dw) {
        JSONObject e = cur(); JSONArray plan = e.optJSONArray("plan");
        try { for (int i = setIdx(e); i < plan.length(); i++) plan.optJSONArray(i).put(0, Math.max(0, plan.optJSONArray(i).optDouble(0) + dw)); } catch (JSONException ignored) { }
        persist(); render();
    }
    private void skipExercise() {
        try { cur().put("skipped", true); } catch (JSONException ignored) { }
        int nx = nextOpen();
        if (nx < 0) setPhase("done", 0);
        else { try { a.put("idx", nx); } catch (JSONException ignored) { } enterReady(true); }
        render();
    }
    private void jumpTo(int i) {
        try { a.put("idx", i); exs().optJSONObject(i).put("skipped", false); } catch (JSONException ignored) { }
        enterReady(true); render();
    }
    void confirmEnd() {
        boolean any = false;
        for (int i = 0; i < exs().length(); i++) if (setIdx(exs().optJSONObject(i)) > 0) any = true;
        AlertDialog.Builder b = new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("End workout?");
        if (any) b.setMessage("Save the sets you've done so far, or discard this workout.").setPositiveButton("Save & finish", (d, w) -> { setPhase("done", 0); render(); });
        else b.setMessage("Nothing logged yet.");
        b.setNegativeButton("Discard", (d, w) -> { st.data.remove("active"); st.save(); stop(); act.goHome(); })
         .setNeutralButton("Keep going", null).show();
    }
    private void saveSession() {
        try {
            JSONObject s = new JSONObject();
            s.put("id", "s" + a.optLong("start")); s.put("date", a.optString("date")); s.put("part", a.optString("part"));
            s.put("tplId", a.optString("tplId")); s.put("name", a.optString("name")); s.put("start", a.optLong("start")); s.put("end", now());
            JSONArray out = new JSONArray(); int prs = 0;
            for (int i = 0; i < exs().length(); i++) {
                JSONObject e = exs().optJSONObject(i); JSONArray done = e.optJSONArray("done");
                if (done.length() == 0) continue;
                out.put(new JSONObject().put("ex", e.optString("ex")).put("sets", done));
            }
            s.put("exercises", out);
            s.put("prs", countPRs());
            st.sessions().put(s);
            st.data.remove("active");
            st.save();
            st.backupToDownloads();
        } catch (JSONException ignored) { }
        stop();
        act.toast("Workout saved");
        act.goHome();
    }
    private int countPRs() {
        int n = 0;
        for (int i = 0; i < exs().length(); i++) {
            JSONObject e = exs().optJSONObject(i); String id = e.optString("ex"), t = st.ex(id).optString("t");
            if (st.history(id).isEmpty()) continue;
            double best = st.best(id), mine = 0; JSONArray d = e.optJSONArray("done");
            for (int k = 0; k < d.length(); k++) mine = Math.max(mine, st.score(t, d.optJSONObject(k).optDouble("w"), d.optJSONObject(k).optInt("r")));
            if (mine > best + 0.01) n++;
        }
        return n;
    }

    /* ======================= view ======================= */
    void render() {
        if (!visible || a == null) return;
        Context c = act;
        LinearLayout root = UI.col(c);
        root.setBackgroundColor(UI.BG);
        root.setPadding(UI.dp(16), UI.dp(12) + act.topInset, UI.dp(16), UI.dp(14) + act.bottomInset);

        // top bar
        LinearLayout top = UI.row(c);
        TextView min = UI.smallButton(c, "Hide", 1);
        min.setOnClickListener(v -> { hide(); act.goHome(); });
        LinearLayout mid = UI.col(c); mid.setGravity(Gravity.CENTER);
        TextView ttl = UI.text(c, a.optString("title"), 15, UI.TEXT, UI.BOLD); ttl.setGravity(Gravity.CENTER); ttl.setSingleLine(true);
        clock = UI.text(c, "0:00", 12.5f, UI.TEXT2, UI.MED); clock.setGravity(Gravity.CENTER);
        mid.addView(ttl); mid.addView(clock);
        TextView end = UI.smallButton(c, "End", 2);
        end.setOnClickListener(v -> confirmEnd());
        top.addView(min); top.addView(mid, UI.weight(1)); top.addView(end);
        root.addView(top);

        ScrollView sv = new ScrollView(c); sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = UI.col(c);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if ("done".equals(phase())) { renderSummary(body, root); act.setScreen(root); return; }

        JSONObject e = cur();
        JSONObject ex = st.ex(e.optString("ex"));
        String t = ex.optString("t");
        int si = Math.min(setIdx(e), e.optInt("sets") - 1);
        JSONArray p = e.optJSONArray("plan").optJSONArray(Math.min(si, e.optJSONArray("plan").length() - 1));
        String ph = phase();

        // progress dots
        LinearLayout dots = UI.row(c);
        for (int i = 0; i < exs().length(); i++) {
            JSONObject x = exs().optJSONObject(i);
            View d = new View(c);
            boolean done = setIdx(x) >= x.optInt("sets") || x.optBoolean("skipped");
            d.setBackground(UI.round(done ? UI.ACCENT : i == a.optInt("idx") ? 0x88FF8B4D : UI.CARD3, 4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UI.dp(4), 1); lp.rightMargin = UI.dp(4);
            dots.addView(d, lp);
        }
        body.addView(dots, UI.withTop(UI.match(), 10));

        TextView eb = UI.eyebrow(c, "Exercise " + (a.optInt("idx") + 1) + " of " + exs().length() + " · set " + (si + 1) + " of " + e.optInt("sets"));
        body.addView(eb, UI.withTop(UI.match(), 14));
        TextView name = UI.text(c, ex.optString("n"), 26, UI.TEXT, UI.BLACK);
        body.addView(name, UI.withTop(UI.match(), 4));
        String target = "s".equals(t) ? "Hold " + p.optInt(1) + " s"
                : ("w".equals(t) ? Store.fmtKg(p.optDouble(0)) + " kg × " : "a".equals(t) ? Store.fmtKg(p.optDouble(0)) + " kg help × " : "") + p.optInt(1) + " reps";
        TextView tg = UI.text(c, "work".equals(ph) ? ("s".equals(t) ? target : "Do " + target + " in " + MainActivity.fmtDur(workSecs(e))) : "Target: " + target, 16, 0xFFFF8B4D, UI.BOLD);
        body.addView(tg, UI.withTop(UI.match(), 4));

        // ring
        ring = new RingView(c);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(UI.dp(260), UI.dp(260)); rlp.gravity = Gravity.CENTER_HORIZONTAL; rlp.topMargin = UI.dp(10);
        body.addView(ring, rlp);
        updateClock();

        // primary controls
        LinearLayout ctr = UI.row(c);
        TextView primary;
        if ("ready".equals(ph)) { primary = UI.button(c, a.optBoolean("waiting") ? "Start set" : "Start now", 0); primary.setOnClickListener(v -> enterWork()); }
        else if ("work".equals(ph)) { primary = UI.button(c, "Done", 4); primary.setOnClickListener(v -> finishWork(true)); }
        else { primary = UI.button(c, "Skip rest", 0); primary.setOnClickListener(v -> finishRest()); }
        TextView pause = UI.button(c, a.optBoolean("paused") && !a.optBoolean("waiting") ? "Resume" : "Pause", 1);
        pause.setOnClickListener(v -> togglePause());
        TextView plus = UI.button(c, "+15s", 1);
        plus.setOnClickListener(v -> addTime(15));
        ctr.addView(primary, UI.weight(1.6f));
        ctr.addView(pause, UI.withLeft(UI.weight(1), 8));
        ctr.addView(plus, UI.withLeft(UI.weight(0.8f), 8));
        body.addView(ctr, UI.withTop(UI.match(), 14));

        // phase panel
        if ("rest".equals(ph)) renderRestPanel(body, e);
        else {
            if ("ready".equals(ph) && ("w".equals(t) || "a".equals(t))) body.addView(stepperRow(c, ("a".equals(t) ? "Help" : "Weight") + " for this exercise", Store.fmtKg(p.optDouble(0)) + " kg",
                    v -> adjustPlanWeight(-ex.optDouble("inc", 2.5)), v -> adjustPlanWeight(ex.optDouble("inc", 2.5))), UI.withTop(UI.match(), 14));
            if ("ready".equals(ph)) { TextView m = UI.body(c, e.optString("msg")); m.setTextColor(0xFF9BE29D); m.setBackground(UI.round(UI.GOOD_SOFT, 14)); m.setPadding(UI.dp(14), UI.dp(10), UI.dp(14), UI.dp(10)); body.addView(m, UI.withTop(UI.match(), 12)); }
            body.addView(cuesCard(c, ex), UI.withTop(UI.match(), 12));
        }

        // music + tools
        body.addView(musicRow(c), UI.withTop(UI.match(), 12));
        LinearLayout tools = UI.row(c);
        TextView how = UI.smallButton(c, "How to do it", 1); how.setOnClickListener(v -> act.showExercise(e.optString("ex")));
        TextView vid = UI.smallButton(c, "Form video", 1); vid.setOnClickListener(v -> act.openVideo(e.optString("ex")));
        TextView list = UI.smallButton(c, "All exercises", 1); list.setOnClickListener(v -> showList());
        tools.addView(how, UI.weight(1)); tools.addView(vid, UI.withLeft(UI.weight(1), 6)); tools.addView(list, UI.withLeft(UI.weight(1), 6));
        body.addView(tools, UI.withTop(UI.match(), 10));
        TextView skip = UI.smallButton(c, "Skip this exercise", 3); skip.setOnClickListener(v -> skipExercise());
        body.addView(skip, UI.withTop(UI.match(), 8));
        body.addView(UI.space(c, 12));
        act.setScreen(root);
    }
    private void renderRestPanel(LinearLayout body, JSONObject next) {
        Context c = act;
        JSONObject le = exs().optJSONObject(a.optInt("lastEx"));
        JSONObject z = le == null ? null : le.optJSONArray("done").optJSONObject(a.optInt("lastSet"));
        if (z != null) {
            JSONObject lex = st.ex(le.optString("ex")); String lt = lex.optString("t");
            LinearLayout card = UI.card(c);
            card.addView(UI.eyebrow(c, "Logged · " + lex.optString("n") + " · set " + (a.optInt("lastSet") + 1)));
            card.addView(UI.small(c, "Fix it if you did more or less:"), UI.withTop(UI.match(), 4));
            if ("w".equals(lt) || "a".equals(lt)) card.addView(stepperRow(c, "a".equals(lt) ? "Help" : "Weight", Store.fmtKg(z.optDouble("w")) + " kg",
                    v -> adjustLogged(-lex.optDouble("inc", 2.5), 0), v -> adjustLogged(lex.optDouble("inc", 2.5), 0)), UI.withTop(UI.match(), 8));
            card.addView(stepperRow(c, "s".equals(lt) ? "Seconds" : "Reps", z.optInt("r") + ("s".equals(lt) ? " s" : ""),
                    v -> adjustLogged(0, "s".equals(lt) ? -5 : -1), v -> adjustLogged(0, "s".equals(lt) ? 5 : 1)), UI.withTop(UI.match(), 8));
            body.addView(card, UI.withTop(UI.match(), 14));
        }
        LinearLayout up = UI.card(c);
        JSONObject nex = st.ex(next.optString("ex"));
        up.addView(UI.eyebrow(c, a.optBoolean("newEx") ? "Up next · new exercise" : "Up next"));
        up.addView(UI.h3(c, nex.optString("n") + " · set " + (setIdx(next) + 1) + " of " + next.optInt("sets")), UI.withTop(UI.match(), 4));
        if (a.optBoolean("newEx")) up.addView(cuesList(c, nex), UI.withTop(UI.match(), 8));
        body.addView(up, UI.withTop(UI.match(), 10));
    }
    private void renderSummary(LinearLayout body, LinearLayout root) {
        Context c = act;
        int sets = 0; double vol = 0;
        for (int i = 0; i < exs().length(); i++) { JSONArray d = exs().optJSONObject(i).optJSONArray("done"); sets += d.length(); String t = st.ex(exs().optJSONObject(i).optString("ex")).optString("t"); for (int k = 0; k < d.length(); k++) if ("w".equals(t)) vol += d.optJSONObject(k).optDouble("w") * d.optJSONObject(k).optInt("r"); }
        int prs = countPRs();
        body.addView(UI.space(c, 30));
        TextView h = UI.h1(c, "Workout complete"); h.setGravity(Gravity.CENTER); body.addView(h, UI.match());
        TextView sub = UI.body(c, a.optString("title")); sub.setGravity(Gravity.CENTER); body.addView(sub, UI.withTop(UI.match(), 4));
        LinearLayout stats = UI.row(c);
        stats.addView(stat(c, MainActivity.fmtDur((int) ((now() - a.optLong("start")) / 1000)), "Duration"), UI.weight(1));
        stats.addView(stat(c, String.valueOf(sets), "Sets"), UI.withLeft(UI.weight(1), 8));
        stats.addView(stat(c, String.valueOf(Math.round(vol)), "Volume kg"), UI.withLeft(UI.weight(1), 8));
        body.addView(stats, UI.withTop(UI.match(), 24));
        LinearLayout coach = UI.card(c);
        coach.addView(UI.eyebrow(c, prs > 0 ? prs + " new personal record" + (prs > 1 ? "s" : "") : "Coach"));
        coach.addView(UI.body(c, prs > 0 ? "That's progressive overload working. Next session FORGE raises the targets for you." :
                st.sessions().length() == 0 ? "First session done! Today was about learning the movements. Next time the targets go up a little." :
                "Solid work. Next session's weights and reps are already picked for you."), UI.withTop(UI.match(), 6));
        body.addView(coach, UI.withTop(UI.match(), 16));
        TextView save = UI.button(c, "Save workout", 0);
        save.setOnClickListener(v -> saveSession());
        root.addView(save, UI.withTop(UI.match(), 10));
        if (!a.optBoolean("celebrated")) { try { a.put("celebrated", true); } catch (JSONException ignored) { } alarm(3); }
    }
    private View stat(Context c, String v, String l) {
        LinearLayout b = UI.col(c); b.setBackground(UI.round(UI.CARD2, 16, UI.LINE)); b.setPadding(UI.dp(12), UI.dp(12), UI.dp(12), UI.dp(12));
        b.addView(UI.text(c, v, 20, UI.TEXT, UI.BLACK)); b.addView(UI.small(c, l));
        return b;
    }
    private View cuesCard(Context c, JSONObject ex) {
        LinearLayout card = UI.cardTint(c, 0x33FF6A1F);
        card.addView(UI.h3(c, "Form reminder"));
        card.addView(cuesList(c, ex), UI.withTop(UI.match(), 10));
        return card;
    }
    private View cuesList(Context c, JSONObject ex) {
        LinearLayout l = UI.col(c);
        JSONArray cues = ex.optJSONArray("cues");
        for (int i = 0; cues != null && i < cues.length(); i++) {
            LinearLayout r = UI.row(c);
            r.addView(UI.badge(c, String.valueOf(i + 1), UI.ACCENT, UI.INK, 26));
            TextView t = UI.text(c, cues.optString(i), 15, UI.TEXT, UI.BOLD);
            r.addView(t, UI.withLeft(UI.weight(1), 12));
            l.addView(r, UI.withTop(UI.match(), i == 0 ? 0 : 8));
        }
        return l;
    }
    private View stepperRow(Context c, String label, String value, View.OnClickListener minus, View.OnClickListener plus) {
        LinearLayout r = UI.row(c);
        r.setBackground(UI.round(UI.CARD2, 16, UI.LINE)); r.setPadding(UI.dp(8), UI.dp(8), UI.dp(8), UI.dp(8));
        TextView m = UI.button(c, "−", 1); m.setTextSize(24); m.setOnClickListener(minus);
        LinearLayout mid = UI.col(c); mid.setGravity(Gravity.CENTER);
        mid.addView(UI.text(c, value, 24, UI.TEXT, UI.BLACK)); mid.addView(UI.small(c, label));
        TextView p = UI.button(c, "+", 1); p.setTextSize(24); p.setOnClickListener(plus);
        r.addView(m, new LinearLayout.LayoutParams(UI.dp(60), UI.dp(56)));
        r.addView(mid, UI.weight(1));
        r.addView(p, new LinearLayout.LayoutParams(UI.dp(60), UI.dp(56)));
        return r;
    }
    private View musicRow(Context c) {
        LinearLayout r = UI.row(c);
        r.setBackground(UI.round(UI.CARD, 16, UI.LINE)); r.setPadding(UI.dp(12), UI.dp(6), UI.dp(6), UI.dp(6));
        TextView pl = UI.text(c, "Music", 14, UI.TEXT, UI.BOLD);
        pl.setOnClickListener(v -> act.openPlaylist());
        r.addView(pl, UI.weight(1));
        String[][] keys = {{"Prev", "prev"}, {"Play/Pause", "play"}, {"Next", "next"}};
        for (String[] k : keys) { TextView b = UI.smallButton(c, k[0], 1); b.setOnClickListener(v -> act.mediaKey(k[1])); r.addView(b, UI.withLeft(UI.wrap(), 6)); }
        TextView open = UI.smallButton(c, "Playlist", 2); open.setOnClickListener(v -> act.openPlaylist());
        r.addView(open, UI.withLeft(UI.wrap(), 6));
        return r;
    }
    private void showList() {
        String[] names = new String[exs().length()];
        for (int i = 0; i < names.length; i++) {
            JSONObject e = exs().optJSONObject(i);
            names[i] = (i + 1) + ". " + st.ex(e.optString("ex")).optString("n") + "  (" + setIdx(e) + "/" + e.optInt("sets") + (e.optBoolean("skipped") ? ", skipped" : "") + ")";
        }
        new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Jump to exercise").setItems(names, (d, i) -> jumpTo(i)).setNegativeButton("Close", null).show();
    }
}
