package app.kharcha.tracker;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Home-screen widget: how far along the goal is, and a mic that starts listening straight away. */
public class GoalWidget extends AppWidgetProvider {

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, GoalWidget.class));
        for (int id : ids) m.updateAppWidget(id, draw(c));
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) m.updateAppWidget(id, draw(c));
    }

    private static PendingIntent open(Context c, String action, int code) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.setAction(action == null ? Intent.ACTION_MAIN : action);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Whole days from today to the goal date, worked out here so it stays right without opening the app. */
    private static long daysTo(String end) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(end);
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, 0);
            t.set(Calendar.MINUTE, 0);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            return Math.max(0, Math.round((d.getTime() - t.getTimeInMillis()) / 86400000.0));
        } catch (Exception e) {
            return 0;
        }
    }

    private static RemoteViews draw(Context c) {
        SharedPreferences p = c.getSharedPreferences(PhonePlugin.PREFS, 0);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.goal_widget);
        String value = p.getString("value", "");
        boolean hide = p.getBoolean("hide", false) || value == null || value.isEmpty();
        v.setOnClickPendingIntent(R.id.w_root, open(c, null, 21));
        v.setOnClickPendingIntent(R.id.w_mic, open(c, PhonePlugin.VOICE, 22));
        v.setViewVisibility(R.id.w_bar, hide ? View.GONE : View.VISIBLE);
        if (hide) {
            v.setTextViewText(R.id.w_value, "Kharcha");
            v.setTextViewText(R.id.w_sub, "Tap the mic and say it");
            return v;
        }
        long days = daysTo(p.getString("end", ""));
        float left = p.getFloat("remaining", 0f);
        v.setTextViewText(R.id.w_value, value + " of " + p.getString("target", ""));
        v.setProgressBar(R.id.w_bar, 100, p.getInt("percent", 0), false);
        String sub = left <= 0 ? "Target reached" : days == 0 ? "Today is the day"
            : "₹" + NumberFormat.getIntegerInstance(new Locale("en", "IN")).format((long) Math.ceil(left / days)) + " a day · " + days + (days == 1 ? " day left" : " days left");
        v.setTextViewText(R.id.w_sub, sub);
        return v;
    }
}
