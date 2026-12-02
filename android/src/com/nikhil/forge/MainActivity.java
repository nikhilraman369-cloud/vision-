package com.nikhil.forge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AlphaAnimation;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** FORGE — native Android workout coach. Part A: home warm-up + tendons. Part B: gym (Push/Pull/Legs). */
public class MainActivity extends Activity {
    private static final int PICK_BACKUP = 7;
    Store st;
    Player player;
    private FrameLayout root;
    private final ArrayDeque<Runnable> back = new ArrayDeque<>();
    int topInset = 0, bottomInset = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UI.init(this);
        getWindow().setStatusBarColor(UI.BG);
        getWindow().setNavigationBarColor(UI.BG);
        st = new Store(this);
        player = new Player(this, st);
        root = new FrameLayout(this);
        root.setBackgroundColor(UI.BG);
        setContentView(root);
        if (player.hasActive()) player.open(); else goHome();
        String today = LocalDate.now().toString();
        if (!today.equals(st.settings().optString("lastBackup")) && st.sessions().length() > 0) st.backupToDownloads();
    }

    @Override protected void onResume() { super.onResume(); }

    /* ======================= navigation ======================= */
    void setScreen(View v) {
        root.removeAllViews();
        root.addView(v, UI.frameMatch());
        AlphaAnimation an = new AlphaAnimation(0.4f, 1f); an.setDuration(160); v.startAnimation(an);
    }
    private void push(Runnable screen) { back.push(screen); screen.run(); }
    void goHome() { fromPlayer = false; back.clear(); push(this::home); }
    @Override
    public void onBackPressed() {
        if (player.hasActive() && player.isVisible()) { player.confirmEnd(); return; }
        if (player.hasActive() && fromPlayer) { fromPlayer = false; back.clear(); player.open(); return; }
        if (back.size() > 1) { back.pop(); back.peek().run(); }
        else super.onBackPressed();
    }
    private boolean fromPlayer = false;
    void keepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** Scrollable page with a title bar. */
    private LinearLayout page(String title, boolean backBtn) {
        LinearLayout outer = UI.col(this);
        if (backBtn) {
            LinearLayout bar = UI.row(this);
            bar.setPadding(UI.dp(12), UI.dp(10), UI.dp(12), UI.dp(6));
            TextView bk = UI.smallButton(this, "Back", 1);
            bk.setOnClickListener(v -> onBackPressed());
            TextView t = UI.text(this, title, 17, UI.TEXT, UI.BOLD); t.setGravity(Gravity.CENTER); t.setSingleLine(true);
            bar.addView(bk); bar.addView(t, UI.weight(1)); bar.addView(new View(this), new LinearLayout.LayoutParams(UI.dp(64), 1));
            outer.addView(bar);
        }
        ScrollView sv = new ScrollView(this); sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = UI.col(this);
        body.setPadding(UI.dp(16), UI.dp(backBtn ? 6 : 18), UI.dp(16), UI.dp(32));
        sv.addView(body);
        outer.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (!backBtn) outer.addView(tabBar());
        setScreen(outer);
        return body;
    }
    private int currentTab = 0;
    private View tabBar() {
        LinearLayout bar = UI.row(this);
        bar.setBackgroundColor(0xFF0E0E10);
        bar.setPadding(UI.dp(6), UI.dp(6), UI.dp(6), UI.dp(8));
        String[] tabs = {"Today", "Program", "Exercises", "History", "Settings"};
        Runnable[] go = {this::home, this::program, this::library, this::history, this::settings};
        for (int i = 0; i < tabs.length; i++) {
            final int k = i;
            TextView t = UI.text(this, tabs[i], 12.5f, i == currentTab ? UI.ACCENT : UI.TEXT3, UI.BOLD);
            t.setGravity(Gravity.CENTER); t.setPadding(0, UI.dp(12), 0, UI.dp(12));
            if (i == currentTab) t.setBackground(UI.round(UI.ACCENT_SOFT, 12));
            t.setOnClickListener(v -> { back.clear(); push(go[k]); });
            bar.addView(t, UI.weight(1));
        }
        return bar;
    }

    /* ======================= HOME ======================= */
    void home() {
        currentTab = 0;
        LinearLayout b = page("", false);
        LocalDate d = LocalDate.now();
        JSONObject s = st.settings();
        int hr = java.time.LocalTime.now().getHour();
        b.addView(UI.h1(this, (hr < 12 ? "Good morning" : hr < 17 ? "Good afternoon" : "Good evening") + ", " + s.optString("name")));
        LinearLayout sub = UI.row(this);
        sub.addView(UI.body(this, d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH)), UI.weight(1));
        int streak = st.streak();
        sub.addView(UI.chip(this, "Streak " + streak, streak > 0 ? UI.ACCENT_SOFT : UI.CARD3, streak > 0 ? 0xFFFF8B4D : UI.TEXT2));
        b.addView(sub, UI.withTop(UI.match(), 4));

        if (player.hasActive()) {
            LinearLayout res = UI.cardTint(this, 0x44FF6A1F);
            res.addView(UI.h3(this, player.activeName() + " is in progress"));
            TextView go = UI.button(this, "Resume workout", 0); go.setOnClickListener(v -> player.open());
            res.addView(go, UI.withTop(UI.match(), 10));
            b.addView(res, UI.withTop(UI.match(), 16));
        }
        LocalDate start = st.startDate();
        if (d.isBefore(start)) {
            LinearLayout c = UI.cardTint(this, 0x44338CED);
            c.addView(UI.eyebrow(this, "Program starts"));
            c.addView(UI.h2(this, start.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + start.getDayOfMonth() + " " + start.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH)), UI.withTop(UI.match(), 6));
            long days = java.time.temporal.ChronoUnit.DAYS.between(d, start);
            JSONObject first = st.partB(start);
            c.addView(UI.body(this, (days == 1 ? "Tomorrow. " : "In " + days + " days. ") + "Day 1 is " + (first != null ? first.optString("name") : "Push A") + ". Until then: do Part A daily and watch the form videos for day 1."), UI.withTop(UI.match(), 6));
            b.addView(c, UI.withTop(UI.match(), 16));
        }

        b.addView(partCard("A", "Part A · at home", st.partA(), d), UI.withTop(UI.match(), 16));
        JSONObject tb = st.partB(d);
        if (tb != null) b.addView(partCard("B", "Part B · at the gym", tb, d), UI.withTop(UI.match(), 12));
        else {
            LinearLayout rest = UI.card(this);
            rest.addView(UI.eyebrow(this, "Part B · gym"));
            rest.addView(UI.h2(this, d.isBefore(start) ? "Not started yet" : "Rest day"), UI.withTop(UI.match(), 6));
            rest.addView(UI.body(this, d.isBefore(start) ? "Gym sessions begin on your start date." : "Muscles grow on rest days. Do Part A, walk, sleep well."), UI.withTop(UI.match(), 4));
            b.addView(rest, UI.withTop(UI.match(), 12));
        }
        b.addView(weekStrip(d), UI.withTop(UI.match(), 16));
        if (tb != null && !st.partDone(d, "B")) b.addView(targetsCard(tb), UI.withTop(UI.match(), 12));
        LinearLayout tip = UI.card(this);
        tip.addView(UI.eyebrow(this, "Coach"));
        tip.addView(UI.body(this, coachTip(d)), UI.withTop(UI.match(), 6));
        b.addView(tip, UI.withTop(UI.match(), 12));
    }
    private String coachTip(LocalDate d) {
        if (st.sessions().length() == 0) return "Every set runs on a timer: GET READY → GO (do the reps before the timer ends) → the phone rings and vibrates → REST → it rings again → next set. Just follow the screen.";
        String[] tips = {"If your form breaks in the last reps, the weight is too heavy. Going lighter is never wrong.",
                "Lower every rep slowly — about 3 seconds. That builds more muscle and stronger tendons.",
                "Film one set from the side and compare it with the form video. Fastest way to fix form.",
                "Brace before every rep: big breath into your stomach, tighten like someone will poke you.",
                "Rest the full time on big lifts. Rushing the rest makes the next set worse."};
        return tips[d.getDayOfYear() % tips.length];
    }
    private View partCard(String part, String label, JSONObject tpl, LocalDate d) {
        boolean done = st.partDone(d, part);
        LinearLayout c = UI.cardTint(this, done ? 0x3353C556 : "A".equals(part) ? 0x44338CED : 0x44FF6A1F);
        LinearLayout r = UI.row(this);
        r.addView(UI.badge(this, part, done ? UI.GOOD : "A".equals(part) ? UI.BLUE : UI.ACCENT, UI.INK, 40));
        LinearLayout tx = UI.col(this);
        tx.addView(UI.eyebrow(this, label));
        tx.addView(UI.h2(this, tpl.optString("name")));
        JSONArray items = tpl.optJSONArray("items");
        int sets = 0; for (int i = 0; items != null && i < items.length(); i++) sets += items.optJSONObject(i).optInt("sets");
        tx.addView(UI.small(this, (items == null ? 0 : items.length()) + " exercises · " + sets + " sets · ~" + st.estMinutes(tpl) + " min"));
        r.addView(tx, UI.withLeft(UI.weight(1), 14));
        c.addView(r);
        LinearLayout btns = UI.row(this);
        TextView go = UI.button(this, done ? "Done ✓  Do again" : "Start Part " + part, done ? 1 : 0);
        go.setOnClickListener(v -> { if (player.hasActive()) { toast("Finish or end the current workout first"); player.open(); } else player.start(part, tpl); });
        TextView view = UI.button(this, "Exercises", 1);
        view.setOnClickListener(v -> push(() -> templatePage(tpl)));
        btns.addView(go, UI.weight(1.5f)); btns.addView(view, UI.withLeft(UI.weight(1), 8));
        c.addView(btns, UI.withTop(UI.match(), 14));
        return c;
    }
    private View weekStrip(LocalDate today) {
        LinearLayout c = UI.card(this);
        c.addView(UI.eyebrow(this, "This week"));
        LinearLayout r = UI.row(this);
        LocalDate mon = today.minusDays(today.getDayOfWeek().getValue() - 1);
        for (int i = 0; i < 7; i++) {
            LocalDate d = mon.plusDays(i);
            JSONObject tb = st.partB(d);
            boolean bDone = st.partDone(d, "B"), aDone = st.partDone(d, "A");
            LinearLayout cell = UI.col(this); cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, UI.dp(8), 0, UI.dp(8));
            if (d.equals(today)) cell.setBackground(UI.round(UI.ACCENT_SOFT, 12));
            cell.addView(UI.text(this, d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH).toUpperCase(), 10.5f, UI.TEXT3, UI.BOLD));
            String code = tb == null ? "–" : tb.optString("name").replace("Push ", "P").replace("Pull ", "L").replace("Legs ", "G");
            TextView t = UI.text(this, bDone ? "✓" : code, 12, bDone ? UI.INK : UI.TEXT2, UI.BLACK);
            t.setGravity(Gravity.CENTER);
            t.setBackground(UI.round(bDone ? UI.ACCENT : UI.CARD3, 9));
            cell.addView(t, UI.withTop(new LinearLayout.LayoutParams(UI.dp(30), UI.dp(30)), 6));
            View dot = new View(this); dot.setBackground(UI.round(aDone ? UI.BLUE : UI.CARD3, 3));
            cell.addView(dot, UI.withTop(new LinearLayout.LayoutParams(UI.dp(6), UI.dp(6)), 6));
            r.addView(cell, UI.weight(1));
        }
        c.addView(r, UI.withTop(UI.match(), 10));
        c.addView(UI.small(this, "Square: Part B (gym) · blue dot: Part A done"), UI.withTop(UI.match(), 8));
        return c;
    }
    private View targetsCard(JSONObject tpl) {
        LinearLayout c = UI.card(this);
        c.addView(UI.h3(this, tpl.optString("name") + " — today's targets"));
        c.addView(UI.small(this, "Picked from your last session"), UI.withTop(UI.match(), 2));
        JSONArray items = tpl.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i); String id = it.optString("ex"); JSONObject ex = st.ex(id); String t = ex.optString("t");
            double[][] per = (double[][]) st.suggest(id, it.optInt("sets"), it.optInt("lo"), it.optInt("hi"))[0];
            StringBuilder reps = new StringBuilder(); for (int k = 0; k < per.length; k++) reps.append(k == 0 ? "" : "/").append((int) per[k][1]);
            String tg = ("w".equals(t) || "a".equals(t) ? Store.fmtKg(per[0][0]) + " kg × " : "") + reps + ("s".equals(t) ? " s" : "");
            LinearLayout r = UI.row(this); r.setPadding(0, UI.dp(10), 0, UI.dp(10));
            r.addView(UI.badge(this, String.valueOf(i + 1), UI.CARD3, UI.TEXT, 26));
            LinearLayout tx = UI.col(this);
            tx.addView(UI.text(this, ex.optString("n"), 14.5f, UI.TEXT, UI.BOLD));
            tx.addView(UI.text(this, tg, 13, 0xFFFF8B4D, UI.BOLD));
            r.addView(tx, UI.withLeft(UI.weight(1), 12));
            r.setOnClickListener(v -> showExercise(id));
            c.addView(r);
        }
        return c;
    }

    /* ======================= PROGRAM ======================= */
    void program() {
        currentTab = 1;
        LinearLayout b = page("", false);
        b.addView(UI.h1(this, "Program"));
        b.addView(UI.body(this, "Push · Pull · Legs, 6 days a week. Part A every day first."), UI.withTop(UI.match(), 4));
        b.addView(templateRow(st.partA(), "Every day · at home"), UI.withTop(UI.match(), 16));
        String[] days = {"6", "0", "1", "2", "3", "4", "5"};
        String[] names = {"Saturday", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday"};
        JSONObject sch = st.lib.optJSONObject("schedule");
        for (int i = 0; i < days.length; i++) {
            String id = sch.isNull(days[i]) ? null : sch.optString(days[i]);
            JSONObject tpl = st.template(id);
            if (tpl == null) { LinearLayout r = UI.card(this); r.addView(UI.eyebrow(this, names[i])); r.addView(UI.h3(this, "Rest day")); b.addView(r, UI.withTop(UI.match(), 10)); }
            else b.addView(templateRow(tpl, names[i] + " · gym"), UI.withTop(UI.match(), 10));
        }
        TextView sd = UI.button(this, "Start date: " + st.startDate(), 1);
        sd.setOnClickListener(v -> pickStartDate());
        b.addView(sd, UI.withTop(UI.match(), 16));
    }
    private View templateRow(JSONObject tpl, String label) {
        LinearLayout c = UI.card(this);
        c.addView(UI.eyebrow(this, label));
        c.addView(UI.h3(this, tpl.optString("name")), UI.withTop(UI.match(), 4));
        c.addView(UI.small(this, tpl.optString("focus") + " · ~" + st.estMinutes(tpl) + " min"), UI.withTop(UI.match(), 2));
        c.setBackground(UI.pressable(UI.round(UI.CARD, 22, UI.LINE), 22));
        c.setOnClickListener(v -> push(() -> templatePage(tpl)));
        return c;
    }
    private void templatePage(JSONObject tpl) {
        LinearLayout b = page(tpl.optString("name"), true);
        b.addView(UI.body(this, tpl.optString("focus")));
        JSONArray items = tpl.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i); String id = it.optString("ex"); JSONObject ex = st.ex(id);
            LinearLayout r = UI.card(this);
            LinearLayout row = UI.row(this);
            row.addView(UI.badge(this, String.valueOf(i + 1), UI.CARD3, UI.TEXT, 30));
            LinearLayout tx = UI.col(this);
            tx.addView(UI.text(this, ex.optString("n"), 15, UI.TEXT, UI.BOLD));
            String rr = "s".equals(ex.optString("t")) ? it.optInt("lo") + "–" + it.optInt("hi") + " s" : it.optInt("lo") + "–" + it.optInt("hi") + " reps";
            tx.addView(UI.small(this, it.optInt("sets") + " sets × " + rr + " · rest " + fmtDur(it.optInt("rest"))));
            row.addView(tx, UI.withLeft(UI.weight(1), 12));
            r.addView(row);
            r.setBackground(UI.pressable(UI.round(UI.CARD, 22, UI.LINE), 22));
            r.setOnClickListener(v -> showExercise(id));
            b.addView(r, UI.withTop(UI.match(), 10));
        }
    }

    /* ======================= EXERCISES ======================= */
    void library() {
        currentTab = 2;
        LinearLayout b = page("", false);
        b.addView(UI.h1(this, "Exercises"));
        b.addView(UI.body(this, "How to do each one, form cues, common mistakes, the machine, and videos."), UI.withTop(UI.match(), 4));
        JSONArray groups = st.lib.optJSONArray("groups");
        JSONObject all = st.lib.optJSONObject("exercises");
        for (int g = 0; groups != null && g < groups.length(); g++) {
            String grp = groups.optString(g);
            List<String> ids = new ArrayList<>();
            for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) { String id = it.next(); if (grp.equals(all.optJSONObject(id).optString("g"))) ids.add(id); }
            if (ids.isEmpty()) continue;
            b.addView(UI.eyebrow(this, grp), UI.withTop(UI.match(), 20));
            LinearLayout list = UI.col(this); list.setBackground(UI.round(UI.CARD, 20, UI.LINE));
            for (int k = 0; k < ids.size(); k++) {
                String id = ids.get(k); JSONObject ex = all.optJSONObject(id);
                LinearLayout r = UI.col(this); r.setPadding(UI.dp(16), UI.dp(12), UI.dp(16), UI.dp(12));
                r.addView(UI.text(this, ex.optString("n"), 15, UI.TEXT, UI.BOLD));
                r.addView(UI.small(this, join(ex.optJSONArray("m"), " · ")));
                r.setBackground(UI.pressable(UI.round(0x00000000, 0), 0));
                r.setOnClickListener(v -> showExercise(id));
                list.addView(r);
                if (k < ids.size() - 1) { View dv = new View(this); dv.setBackgroundColor(UI.LINE); list.addView(dv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
            }
            b.addView(list, UI.withTop(UI.match(), 8));
        }
    }
    void showExercise(String id) { fromPlayer = player.isVisible(); player.hide(); push(() -> exercisePage(id)); }
    private void exercisePage(String id) {
        JSONObject ex = st.ex(id);
        LinearLayout b = page(ex.optString("n"), true);
        b.addView(UI.h1(this, ex.optString("n")));
        if (!ex.optString("aka").isEmpty()) b.addView(UI.small(this, "Also called: " + ex.optString("aka")), UI.withTop(UI.match(), 2));
        b.addView(UI.body(this, "Trains: " + join(ex.optJSONArray("m"), ", ")), UI.withTop(UI.match(), 8));
        if (!ex.optString("tempo").isEmpty()) b.addView(UI.body(this, "Tempo: " + ex.optString("tempo")), UI.withTop(UI.match(), 2));

        LinearLayout vids = UI.row(this);
        TextView v1 = UI.button(this, "Watch form video", 0); v1.setOnClickListener(v -> openVideo(id));
        TextView v2 = UI.button(this, "More videos", 1); v2.setOnClickListener(v -> openUrl("https://www.youtube.com/results?search_query=" + Uri.encode(ex.optString("n") + " proper form")));
        vids.addView(v1, UI.weight(1.4f)); vids.addView(v2, UI.withLeft(UI.weight(1), 8));
        b.addView(vids, UI.withTop(UI.match(), 16));

        LinearLayout cues = UI.cardTint(this, 0x33FF6A1F);
        cues.addView(UI.h3(this, "Form check — focus on these 3"));
        JSONArray cu = ex.optJSONArray("cues");
        for (int i = 0; cu != null && i < cu.length(); i++) {
            LinearLayout r = UI.row(this);
            r.addView(UI.badge(this, String.valueOf(i + 1), UI.ACCENT, UI.INK, 26));
            r.addView(UI.text(this, cu.optString(i), 15, UI.TEXT, UI.BOLD), UI.withLeft(UI.weight(1), 12));
            cues.addView(r, UI.withTop(UI.match(), 10));
        }
        b.addView(cues, UI.withTop(UI.match(), 14));

        JSONArray eq = ex.optJSONArray("eq");
        for (int i = 0; eq != null && i < eq.length(); i++) {
            JSONObject q = st.equip(eq.optString(i)); if (q == null) continue;
            LinearLayout c = UI.card(this);
            c.addView(UI.eyebrow(this, "Equipment"));
            c.addView(UI.h3(this, q.optString("n")), UI.withTop(UI.match(), 4));
            c.addView(UI.body(this, "Looks like: " + q.optString("look")), UI.withTop(UI.match(), 6));
            c.addView(UI.body(this, "Set it up: " + q.optString("use")), UI.withTop(UI.match(), 6));
            TextView ph = UI.smallButton(this, "See photos", 1);
            ph.setOnClickListener(v -> openUrl("https://www.google.com/search?tbm=isch&q=" + Uri.encode(q.optString("n") + " gym")));
            c.addView(ph, UI.withTop(UI.wrap(), 10));
            b.addView(c, UI.withTop(UI.match(), 10));
        }
        b.addView(listCard("Set-up", ex.optJSONArray("setup")), UI.withTop(UI.match(), 10));
        b.addView(listCard("How to do it", ex.optJSONArray("steps")), UI.withTop(UI.match(), 10));
        LinearLayout mis = UI.card(this);
        mis.addView(UI.h3(this, "Common mistakes (and the fix)"));
        JSONArray m = ex.optJSONArray("mis");
        for (int i = 0; m != null && i < m.length(); i++) {
            JSONArray pr = m.optJSONArray(i);
            LinearLayout box = UI.col(this); box.setBackground(UI.round(UI.CARD2, 14)); box.setPadding(UI.dp(12), UI.dp(10), UI.dp(12), UI.dp(10));
            box.addView(UI.text(this, "✗  " + pr.optString(0), 14, 0xFFFF9C9D, UI.BOLD));
            box.addView(UI.text(this, "✓  " + pr.optString(1), 13.5f, UI.TEXT2, UI.REG), UI.withTop(UI.match(), 4));
            mis.addView(box, UI.withTop(UI.match(), 8));
        }
        b.addView(mis, UI.withTop(UI.match(), 10));
        if (!ex.optString("tendonNote").isEmpty()) { LinearLayout tn = UI.card(this); tn.addView(UI.h3(this, "Tendon benefit")); tn.addView(UI.body(this, ex.optString("tendonNote")), UI.withTop(UI.match(), 6)); b.addView(tn, UI.withTop(UI.match(), 10)); }
        List<JSONArray> hist = st.history(id);
        LinearLayout hc = UI.card(this);
        hc.addView(UI.h3(this, "Your history"));
        if (hist.isEmpty()) hc.addView(UI.body(this, "No sets yet. Your numbers show up here after a workout."), UI.withTop(UI.match(), 6));
        for (int i = hist.size() - 1; i >= Math.max(0, hist.size() - 6); i--) hc.addView(UI.body(this, setsText(ex.optString("t"), hist.get(i))), UI.withTop(UI.match(), 6));
        b.addView(hc, UI.withTop(UI.match(), 10));
        if (player.hasActive()) { TextView back = UI.button(this, "Back to workout", 0); back.setOnClickListener(v -> { fromPlayer = false; this.back.clear(); player.open(); }); b.addView(back, UI.withTop(UI.match(), 16)); }
    }
    private View listCard(String title, JSONArray items) {
        LinearLayout c = UI.card(this);
        c.addView(UI.h3(this, title));
        for (int i = 0; items != null && i < items.length(); i++) {
            LinearLayout r = UI.row(this); r.setGravity(Gravity.TOP);
            r.addView(UI.badge(this, String.valueOf(i + 1), UI.CARD3, UI.TEXT, 24));
            r.addView(UI.text(this, items.optString(i), 14.5f, UI.TEXT, UI.REG), UI.withLeft(UI.weight(1), 12));
            c.addView(r, UI.withTop(UI.match(), 10));
        }
        return c;
    }

    /* ======================= HISTORY ======================= */
    void history() {
        currentTab = 3;
        LinearLayout b = page("", false);
        b.addView(UI.h1(this, "History"));
        JSONArray ss = st.sessions();
        int gym = 0; for (int i = 0; i < ss.length(); i++) if ("B".equals(ss.optJSONObject(i).optString("part"))) gym++;
        b.addView(UI.body(this, ss.length() + " sessions · " + gym + " gym workouts · streak " + st.streak()), UI.withTop(UI.match(), 4));
        if (ss.length() == 0) { LinearLayout e = UI.card(this); e.addView(UI.h3(this, "No workouts yet")); e.addView(UI.body(this, "Finish Part A or Part B and it appears here with every set."), UI.withTop(UI.match(), 6)); b.addView(e, UI.withTop(UI.match(), 16)); }
        List<JSONObject> list = new ArrayList<>(); for (int i = 0; i < ss.length(); i++) list.add(ss.optJSONObject(i));
        Collections.reverse(list);
        for (JSONObject s : list) {
            LinearLayout c = UI.card(this);
            LocalDate d = LocalDate.parse(s.optString("date"));
            c.addView(UI.eyebrow(this, d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " · Part " + s.optString("part")));
            c.addView(UI.h3(this, s.optString("name")), UI.withTop(UI.match(), 4));
            int mins = (int) Math.max(1, (s.optLong("end") - s.optLong("start")) / 60000);
            c.addView(UI.small(this, mins + " min · " + s.optJSONArray("exercises").length() + " exercises" + (s.optInt("prs") > 0 ? " · " + s.optInt("prs") + " PR" : "")), UI.withTop(UI.match(), 2));
            c.setBackground(UI.pressable(UI.round(UI.CARD, 22, UI.LINE), 22));
            c.setOnClickListener(v -> push(() -> sessionPage(s)));
            b.addView(c, UI.withTop(UI.match(), 10));
        }
    }
    private void sessionPage(JSONObject s) {
        LinearLayout b = page(s.optString("name"), true);
        b.addView(UI.body(this, s.optString("date") + " · Part " + s.optString("part")));
        JSONArray exs = s.optJSONArray("exercises");
        for (int i = 0; exs != null && i < exs.length(); i++) {
            JSONObject e = exs.optJSONObject(i); JSONObject ex = st.ex(e.optString("ex"));
            LinearLayout c = UI.card(this);
            c.addView(UI.h3(this, ex.optString("n", e.optString("ex"))));
            c.addView(UI.body(this, setsText(ex.optString("t"), e.optJSONArray("sets"))), UI.withTop(UI.match(), 4));
            b.addView(c, UI.withTop(UI.match(), 10));
        }
        TextView del = UI.button(this, "Delete this workout", 3);
        del.setOnClickListener(v -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Delete workout?").setMessage("It will be removed from your history.")
                .setPositiveButton("Delete", (d, w) -> { JSONArray a = st.sessions(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) == s) { a.remove(i); break; } st.save(); onBackPressed(); }).setNegativeButton("Cancel", null).show());
        b.addView(del, UI.withTop(UI.match(), 20));
    }
    private String setsText(String t, JSONArray sets) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; sets != null && i < sets.length(); i++) {
            JSONObject z = sets.optJSONObject(i);
            sb.append(i == 0 ? "" : "   ");
            if ("w".equals(t) || "a".equals(t)) sb.append(Store.fmtKg(z.optDouble("w"))).append("×").append(z.optInt("r"));
            else sb.append(z.optInt("r")).append("s".equals(t) ? "s" : "");
        }
        return sb.toString();
    }

    /* ======================= SETTINGS ======================= */
    void settings() {
        currentTab = 4;
        LinearLayout b = page("", false);
        JSONObject s = st.settings();
        b.addView(UI.h1(this, "Settings"));
        b.addView(UI.body(this, "Your data is saved on this phone after every change, and backed up to Downloads/FORGE-backup.json" + (s.optString("lastBackup").isEmpty() ? "." : " (last: " + s.optString("lastBackup") + ").")), UI.withTop(UI.match(), 6));
        b.addView(settingRow("Name", s.optString("name"), v -> editText("Name", "name", false)), UI.withTop(UI.match(), 16));
        b.addView(settingRow("Body weight", Store.fmtKg(s.optDouble("bodyweight", 60)) + " kg", v -> editText("Body weight (kg)", "bodyweight", true)), UI.withTop(UI.match(), 8));
        b.addView(settingRow("Program start date", s.optString("startDate"), v -> pickStartDate()), UI.withTop(UI.match(), 8));
        b.addView(settingRow("YouTube Music playlist", s.optString("playlist").isEmpty() ? "Tap to add your playlist link" : "Saved", v -> editText("Playlist link (YouTube Music → Share → Copy link)", "playlist", false)), UI.withTop(UI.match(), 8));
        b.addView(settingRow("Seconds per rep (work timer)", s.optInt("secPerRep", 4) + " s", v -> cycleSecPerRep()), UI.withTop(UI.match(), 8));
        b.addView(toggleRow("Start the next set automatically", "autoNext"), UI.withTop(UI.match(), 8));
        b.addView(toggleRow("Sound (beeps)", "sound"), UI.withTop(UI.match(), 8));
        b.addView(toggleRow("Vibration", "vibrate"), UI.withTop(UI.match(), 8));
        TextView bk = UI.button(this, "Back up now", 2);
        bk.setOnClickListener(v -> { toast(st.backupToDownloads() ? "Saved to Downloads/FORGE-backup.json" : "Backup failed"); settings(); });
        b.addView(bk, UI.withTop(UI.match(), 16));
        TextView rs = UI.button(this, "Restore from a backup file", 1);
        rs.setOnClickListener(v -> { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*"); startActivityForResult(i, PICK_BACKUP); });
        b.addView(rs, UI.withTop(UI.match(), 8));
        b.addView(UI.small(this, "How the timer works: GET READY → GO (work timer = reps × seconds per rep) → ring + vibrate → REST → ring + vibrate → next set. Tap Done if you finish early."), UI.withTop(UI.match(), 16));
        b.addView(UI.small(this, "FORGE is a training coach, not medical advice. Stop any exercise that causes sharp or joint pain."), UI.withTop(UI.match(), 8));
    }
    private View settingRow(String label, String value, View.OnClickListener l) {
        LinearLayout r = UI.row(this);
        r.setPadding(UI.dp(16), UI.dp(14), UI.dp(16), UI.dp(14));
        r.setBackground(UI.pressable(UI.round(UI.CARD, 18, UI.LINE), 18));
        LinearLayout tx = UI.col(this);
        tx.addView(UI.text(this, label, 15, UI.TEXT, UI.BOLD));
        tx.addView(UI.small(this, value));
        r.addView(tx, UI.weight(1));
        r.addView(UI.text(this, "›", 22, UI.TEXT3, UI.BOLD));
        r.setOnClickListener(l);
        return r;
    }
    private View toggleRow(String label, String key) {
        boolean on = st.settings().optBoolean(key, true);
        return settingRow(label, on ? "On" : "Off", v -> { try { st.settings().put(key, !on); } catch (Exception ignored) { } st.save(); settings(); });
    }
    private void cycleSecPerRep() {
        int v = st.settings().optInt("secPerRep", 4); v = v >= 6 ? 3 : v + 1;
        try { st.settings().put("secPerRep", v); } catch (Exception ignored) { }
        st.save(); settings();
    }
    private void editText(String title, String key, boolean number) {
        EditText in = new EditText(this);
        in.setText(st.settings().optString(key));
        in.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setView(in)
                .setPositiveButton("Save", (d, w) -> {
                    String v = in.getText().toString().trim();
                    try { if (number) { double x = Double.parseDouble(v); if (x > 20) st.settings().put(key, x); } else st.settings().put(key, v); } catch (Exception ignored) { }
                    st.save(); settings();
                }).setNegativeButton("Cancel", null).show();
    }
    private void pickStartDate() {
        LocalDate d = st.startDate();
        new DatePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, (v, y, m, day) -> {
            try { st.settings().put("startDate", LocalDate.of(y, m + 1, day).toString()); } catch (Exception ignored) { }
            st.save(); toast("Start date saved"); back.peek().run();
        }, d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show();
    }
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == PICK_BACKUP && res == RESULT_OK && data != null && data.getData() != null) { toast(st.restore(data.getData())); goHome(); return; }
        super.onActivityResult(req, res, data);
    }

    /* ======================= helpers ======================= */
    static String fmtDur(int s) { s = Math.max(0, s); return (s / 60) + ":" + String.format(Locale.US, "%02d", s % 60); }
    static String join(JSONArray a, String sep) { StringBuilder b = new StringBuilder(); for (int i = 0; a != null && i < a.length(); i++) b.append(i == 0 ? "" : sep).append(a.optString(i)); return b.toString(); }
    void openUrl(String url) { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { toast("No app can open this link"); } }
    void openVideo(String exId) {
        JSONArray v = st.ex(exId).optJSONArray("v");
        if (v != null && v.length() > 0) openUrl("https://www.youtube.com/watch?v=" + v.optString(0));
        else openUrl("https://www.youtube.com/results?search_query=" + Uri.encode(st.ex(exId).optString("n") + " proper form"));
    }
    void openPlaylist() {
        String p = st.settings().optString("playlist");
        if (p.isEmpty()) { toast("Add your playlist in Settings first"); return; }
        openUrl(p);
    }
    void mediaKey(String cmd) {
        int code = "next".equals(cmd) ? KeyEvent.KEYCODE_MEDIA_NEXT : "prev".equals(cmd) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }
}
