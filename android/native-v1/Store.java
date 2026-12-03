package com.nikhil.forge;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * All app data lives in one JSON file in the app's private storage (forge-data.json),
 * written atomically after every change. A backup copy goes to Downloads/FORGE-backup.json.
 */
final class Store {
    final Context ctx;
    JSONObject lib;          // exercises, equipment, program (read-only, from assets)
    JSONObject data;         // user data: settings, sessions, active workout

    Store(Context c) {
        ctx = c.getApplicationContext();
        try { lib = new JSONObject(readStream(ctx.getAssets().open("data.json"))); } catch (Exception e) { lib = new JSONObject(); }
        load();
    }

    /* ---------------- persistence ---------------- */
    private File file() { return new File(ctx.getFilesDir(), "forge-data.json"); }
    private void load() {
        try {
            File f = file();
            if (f.exists()) data = new JSONObject(readStream(new FileInputStream(f)));
        } catch (Exception e) { data = null; }
        if (data == null) {
            File bak = new File(ctx.getFilesDir(), "forge-data.bak");
            try { if (bak.exists()) data = new JSONObject(readStream(new FileInputStream(bak))); } catch (Exception e) { data = null; }
        }
        if (data == null) data = new JSONObject();
        try {
            if (!data.has("sessions")) data.put("sessions", new JSONArray());
            JSONObject s = data.optJSONObject("settings");
            if (s == null) { s = new JSONObject(); data.put("settings", s); }
            putDefault(s, "name", "Nikhil");
            putDefault(s, "bodyweight", 60);
            putDefault(s, "startDate", lib.optString("startDate", "2026-12-05"));
            putDefault(s, "playlist", "");
            putDefault(s, "sound", true);
            putDefault(s, "vibrate", true);
            putDefault(s, "secPerRep", 4);
            putDefault(s, "autoNext", true);
        } catch (JSONException ignored) { }
    }
    private static void putDefault(JSONObject o, String k, Object v) throws JSONException { if (!o.has(k)) o.put(k, v); }

    synchronized void save() {
        try {
            File tmp = new File(ctx.getFilesDir(), "forge-data.tmp");
            try (FileOutputStream os = new FileOutputStream(tmp)) { os.write(data.toString().getBytes(StandardCharsets.UTF_8)); os.getFD().sync(); }
            File f = file();
            if (f.exists()) { File bak = new File(ctx.getFilesDir(), "forge-data.bak"); bak.delete(); f.renameTo(bak); }
            tmp.renameTo(f);
        } catch (Exception ignored) { }
    }

    /** Backup file in Downloads (kept even if the app is uninstalled). */
    boolean backupToDownloads() {
        byte[] bytes;
        try { JSONObject b = new JSONObject(data.toString()); b.put("app", "FORGE-native"); b.put("exportedAt", System.currentTimeMillis()); bytes = b.toString().getBytes(StandardCharsets.UTF_8); }
        catch (JSONException e) { return false; }
        String name = "FORGE-backup.json";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Uri uri = null;
                try (Cursor c = ctx.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{MediaStore.MediaColumns._ID},
                        MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{name}, null)) {
                    if (c != null && c.moveToFirst()) uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(c.getLong(0)));
                }
                if (uri == null) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                }
                if (uri == null) return false;
                try (OutputStream os = ctx.getContentResolver().openOutputStream(uri, "wt")) { os.write(bytes); }
            } else {
                File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                try (FileOutputStream os = new FileOutputStream(new File(dir, name))) { os.write(bytes); }
            }
            settings().put("lastBackup", LocalDate.now().toString());
            save();
            return true;
        } catch (Exception e) { return false; }
    }
    /** Restore from a backup file (native backup, or the older web-app backup's workouts). */
    String restore(Uri uri) {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            JSONObject b = new JSONObject(readStream(in));
            if (b.has("sessions") && b.has("settings")) {
                b.remove("app"); b.remove("exportedAt");
                data = b; load(); save();
                return "Restored " + sessions().length() + " workouts";
            }
            JSONArray ws = b.optJSONArray("workouts");
            if (ws != null) {
                int n = 0;
                for (int i = 0; i < ws.length(); i++) {
                    JSONObject w = ws.getJSONObject(i);
                    JSONObject s = new JSONObject();
                    s.put("id", w.optString("id")); s.put("date", w.optString("date"));
                    s.put("part", w.optString("tplId").equals("DH") ? "A" : "B");
                    s.put("name", w.optString("name")); s.put("start", w.optLong("startedAt")); s.put("end", w.optLong("endedAt"));
                    JSONArray exs = new JSONArray();
                    JSONArray we = w.optJSONArray("exercises");
                    for (int j = 0; we != null && j < we.length(); j++) {
                        JSONObject e = we.getJSONObject(j); JSONObject ne = new JSONObject(); ne.put("ex", e.optString("ex"));
                        JSONArray sets = new JSONArray(); JSONArray es = e.optJSONArray("sets");
                        for (int k = 0; es != null && k < es.length(); k++) { JSONObject z = es.getJSONObject(k); sets.put(new JSONObject().put("w", z.optDouble("w", 0)).put("r", z.optInt("r", 0))); }
                        ne.put("sets", sets); exs.put(ne);
                    }
                    s.put("exercises", exs);
                    if (!hasSession(s.optString("id"))) { sessions().put(s); n++; }
                }
                save();
                return "Imported " + n + " workouts";
            }
            return "That file is not a FORGE backup";
        } catch (Exception e) { return "Could not read that file"; }
    }
    private boolean hasSession(String id) { JSONArray a = sessions(); for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return true; return false; }

    static String readStream(InputStream in) throws java.io.IOException {
        try (InputStream is = in) { ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n; while ((n = is.read(buf)) > 0) bo.write(buf, 0, n); return bo.toString("UTF-8"); }
    }

    /* ---------------- accessors ---------------- */
    JSONObject settings() { return data.optJSONObject("settings"); }
    JSONArray sessions() { return data.optJSONArray("sessions"); }
    JSONObject ex(String id) { JSONObject e = lib.optJSONObject("exercises").optJSONObject(id); return e != null ? e : new JSONObject(); }
    JSONObject equip(String id) { return lib.optJSONObject("equipment").optJSONObject(id); }
    JSONObject partA() { return lib.optJSONObject("partA"); }
    JSONObject template(String id) { return id == null ? null : lib.optJSONObject("templates").optJSONObject(id); }
    LocalDate startDate() { try { return LocalDate.parse(settings().optString("startDate")); } catch (Exception e) { return LocalDate.now(); } }

    /** Part B template for a date (null = rest day or before the program starts). */
    JSONObject partB(LocalDate d) {
        if (d.isBefore(startDate())) return null;
        int dow = d.getDayOfWeek().getValue() % 7; // Sunday = 0
        JSONObject sch = lib.optJSONObject("schedule");
        String id = sch.isNull(String.valueOf(dow)) ? null : sch.optString(String.valueOf(dow), null);
        return template(id);
    }

    List<JSONObject> sessionsOn(String date) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = sessions();
        for (int i = 0; i < a.length(); i++) { JSONObject s = a.optJSONObject(i); if (date.equals(s.optString("date"))) out.add(s); }
        return out;
    }
    boolean partDone(LocalDate d, String part) { for (JSONObject s : sessionsOn(d.toString())) if (part.equals(s.optString("part"))) return true; return false; }

    /** Training streak: planned gym days with Part B done (rest days never break it). */
    int streak() {
        LocalDate d = LocalDate.now(); int n = 0;
        if (partB(d) != null && partDone(d, "B")) n++;
        d = d.minusDays(1);
        LocalDate start = startDate();
        while (!d.isBefore(start)) {
            if (partB(d) != null) { if (partDone(d, "B")) n++; else break; }
            d = d.minusDays(1);
        }
        return n;
    }

    /* ---------------- progression ---------------- */
    /** Sets done for an exercise in past sessions, newest last. */
    List<JSONArray> history(String exId) {
        List<JSONArray> out = new ArrayList<>();
        JSONArray a = sessions();
        for (int i = 0; i < a.length(); i++) {
            JSONArray exs = a.optJSONObject(i).optJSONArray("exercises");
            for (int j = 0; exs != null && j < exs.length(); j++) {
                JSONObject e = exs.optJSONObject(j);
                if (exId.equals(e.optString("ex")) && e.optJSONArray("sets") != null && e.optJSONArray("sets").length() > 0) out.add(e.optJSONArray("sets"));
            }
        }
        return out;
    }
    double score(String type, double w, int r) {
        double bw = settings().optDouble("bodyweight", 60);
        if ("w".equals(type)) return w * (1 + r / 30.0);
        if ("a".equals(type)) return Math.max(0, bw - w) * (1 + r / 30.0);
        return r;
    }
    double best(String exId) {
        String t = ex(exId).optString("t");
        double b = 0;
        for (JSONArray sets : history(exId)) for (int i = 0; i < sets.length(); i++) { JSONObject z = sets.optJSONObject(i); b = Math.max(b, score(t, z.optDouble("w", 0), z.optInt("r", 0))); }
        return b;
    }
    static double roundTo(double v, double step) { return Math.max(0, Math.round(v / step) * step); }

    /** Double progression: add reps until every set hits the top of the range, then add weight. Returns [weight, reps] per set and a message. */
    Object[] suggest(String exId, int sets, int lo, int hi) {
        JSONObject ex = ex(exId); String t = ex.optString("t");
        double inc = ex.optDouble("inc", 2.5), start = ex.optDouble("start", 0);
        List<JSONArray> h = history(exId);
        double[][] per = new double[sets][2];
        if (h.isEmpty()) {
            for (int i = 0; i < sets; i++) { per[i][0] = ("w".equals(t) || "a".equals(t)) ? start : 0; per[i][1] = lo; }
            String msg = "s".equals(t) ? "First time: hold " + lo + "–" + hi + " s with perfect form."
                    : "b".equals(t) ? "First time: " + lo + "–" + hi + " clean reps. Stop 1–2 reps before failure."
                    : "a".equals(t) ? "First time: " + fmtKg(start) + " kg of help. More help = easier."
                    : "First time: start light at " + fmtKg(start) + " kg. Last 2 reps hard, form perfect.";
            return new Object[]{per, msg};
        }
        JSONArray last = h.get(h.size() - 1);
        int n = last.length();
        boolean allTop = n >= sets; double topW = 0, minW = 1e9;
        StringBuilder lastTxt = new StringBuilder();
        for (int i = 0; i < n; i++) {
            JSONObject z = last.optJSONObject(i); int r = z.optInt("r"); double w = z.optDouble("w", 0);
            if (r < hi) allTop = false; topW = Math.max(topW, w); minW = Math.min(minW, w);
            lastTxt.append(i == 0 ? "" : ", ").append(r);
        }
        String lt = ("w".equals(t) || "a".equals(t)) ? fmtKg("a".equals(t) ? minW : topW) + " kg × " + lastTxt : lastTxt + ("s".equals(t) ? " s" : " reps");
        int firstR = last.optJSONObject(0).optInt("r");
        for (int i = 0; i < sets; i++) {
            int prevR = (i < n ? last.optJSONObject(i) : last.optJSONObject(n - 1)).optInt("r");
            if ("s".equals(t)) { per[i][0] = 0; per[i][1] = allTop ? hi : Math.min(hi, prevR + 5); }
            else if ("b".equals(t)) { per[i][0] = 0; per[i][1] = allTop ? hi : Math.min(hi, prevR + 1); }
            else if ("a".equals(t)) { per[i][0] = allTop ? roundTo(Math.max(0, minW - 5), 5) : minW; per[i][1] = allTop ? lo : Math.min(hi, prevR + 1); }
            else if (allTop) { per[i][0] = roundTo(topW + inc, inc); per[i][1] = lo; }
            else if (firstR < lo - 2) { per[i][0] = roundTo(topW * 0.9, inc); per[i][1] = lo; }
            else { per[i][0] = topW; per[i][1] = Math.min(hi, prevR + 1); }
        }
        String msg;
        if (allTop && ("w".equals(t) || "a".equals(t))) msg = "Last time " + lt + " — every set hit " + hi + ". Level up: " + fmtKg(per[0][0]) + " kg × " + lo + ".";
        else if (allTop) msg = "Last time " + lt + " — top of the range! Slow the lowering to 4 s to make it harder.";
        else if ("w".equals(t) && firstR < lo - 2) msg = "Last time was a grind (" + lt + "). Drop to " + fmtKg(per[0][0]) + " kg and own every rep.";
        else msg = "Last time " + lt + " → today aim for " + ((("w".equals(t) || "a".equals(t))) ? fmtKg(per[0][0]) + " kg × " : "") + repsList(per) + ("s".equals(t) ? " s" : "") + ".";
        return new Object[]{per, msg};
    }
    private static String repsList(double[][] per) { StringBuilder b = new StringBuilder(); for (int i = 0; i < per.length; i++) b.append(i == 0 ? "" : ", ").append((int) per[i][1]); return b.toString(); }
    static String fmtKg(double v) { return Math.abs(v - Math.round(v)) < 0.05 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.US, "%.1f", v); }

    /** Session length estimate in minutes. */
    int estMinutes(JSONObject tpl) {
        JSONArray items = tpl.optJSONArray("items"); double s = 0; int spr = settings().optInt("secPerRep", 4);
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i); String t = ex(it.optString("ex")).optString("t");
            int sets = it.optInt("sets"), lo = it.optInt("lo"), hi = it.optInt("hi"), rest = it.optInt("rest");
            double work = "s".equals(t) ? (lo + hi) / 2.0 : Math.min(75, hi * spr + 5);
            s += sets * work + sets * rest + 10;
        }
        return (int) Math.max(5, Math.round(s / 60));
    }
    static Iterator<String> keys(JSONObject o) { return o.keys(); }
}
