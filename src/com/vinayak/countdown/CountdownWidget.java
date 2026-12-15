package com.vinayak.countdown;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Home-screen widget showing one countdown. Every widget has its own look (see {@link Cfg}),
 * chosen in {@link WidgetConfigActivity}. Widgets refresh themselves only when the number they
 * show changes, using one non-waking alarm for all of them; the "Live" style ticks on its own.
 */
public class CountdownWidget extends AppWidgetProvider {
    static final String ACTION_TICK = "com.vinayak.countdown.WIDGET_TICK";
    static final String ACTION_OPEN = "com.vinayak.countdown.WIDGET_OPEN";
    private static final String WPREFS = "widgets";
    private static final int FLAG_IMMUTABLE = 0x04000000;
    static final long SEC = 1000L, MIN = 60000L, HOUR = 3600000L, DAY = 86400000L;

    static final String[] COLORS = {"#7c9cff", "#4fd1a5", "#ffb84d", "#ff7a90", "#b58cff", "#4cc3f5", "#f5d547", "#ff8a5c"};

    /** One widget's settings. */
    static final class Cfg {
        String item = "";        // countdown id; "" = whichever is next
        String style = "days";   // days | dhm | live | pct
        String theme = "dark";   // dark | black | light | color
        int opacity = 100;       // background opacity, 0..100
        String color = "";       // accent; "" = the countdown's own color
        int corners = 1;         // 0 square, 1 rounded, 2 round
        int size = 1;            // 0 small, 1 normal, 2 large
        boolean showName = true, showDate = true, showBar = true;
        String tap = "open";     // open | settings

        String toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("item", item).put("style", style).put("theme", theme).put("opacity", opacity)
                        .put("color", color).put("corners", corners).put("size", size)
                        .put("name", showName).put("date", showDate).put("bar", showBar).put("tap", tap);
            } catch (Exception ignored) {
            }
            return o.toString();
        }

        static Cfg from(String s) {
            Cfg c = new Cfg();
            if (s == null) return c;
            try {
                JSONObject o = new JSONObject(s);
                c.item = o.optString("item", c.item);
                c.style = o.optString("style", c.style);
                c.theme = o.optString("theme", c.theme);
                c.opacity = o.optInt("opacity", c.opacity);
                c.color = o.optString("color", c.color);
                c.corners = o.optInt("corners", c.corners);
                c.size = o.optInt("size", c.size);
                c.showName = o.optBoolean("name", c.showName);
                c.showDate = o.optBoolean("date", c.showDate);
                c.showBar = o.optBoolean("bar", c.showBar);
                c.tap = o.optString("tap", c.tap);
            } catch (Exception ignored) {
            }
            return c;
        }
    }

    static final class Built {
        final RemoteViews views;
        final long next;   // when this widget next needs redrawing (Long.MAX_VALUE = not until data changes)

        Built(RemoteViews views, long next) {
            this.views = views;
            this.next = next;
        }
    }

    // ---------- storage ----------

    private static SharedPreferences wp(Context ctx) {
        return ctx.getSharedPreferences(WPREFS, Context.MODE_PRIVATE);
    }

    static boolean hasCfg(Context ctx, int id) {
        return wp(ctx).contains("w" + id);
    }

    static Cfg load(Context ctx, int id) {
        return Cfg.from(wp(ctx).getString("w" + id, null));
    }

    static void save(Context ctx, int id, Cfg cfg) {
        wp(ctx).edit().putString("w" + id, cfg.toJson()).apply();
    }

    static JSONArray loadItems(Context ctx) {
        try {
            String raw = ctx.getSharedPreferences(Scheduler.PREFS, Context.MODE_PRIVATE).getString("data", "{}");
            JSONArray a = new JSONObject(raw).optJSONArray("items");
            if (a != null) return a;
        } catch (Exception ignored) {
        }
        return new JSONArray();
    }

    // ---------- provider callbacks ----------

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (ACTION_TICK.equals(intent.getAction())) updateAll(ctx);
        else super.onReceive(ctx, intent);
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        updateAll(ctx);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr, int id, Bundle options) {
        updateAll(ctx);
    }

    @Override
    public void onDeleted(Context ctx, int[] ids) {
        SharedPreferences.Editor e = wp(ctx).edit();
        for (int id : ids) e.remove("w" + id);
        e.apply();
    }

    @Override
    public void onDisabled(Context ctx) {
        schedule(ctx, Long.MAX_VALUE);
    }

    /** Redraw every widget and set the alarm for the next change. Safe to call any time. */
    static synchronized void updateAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        if (mgr == null) return;
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, CountdownWidget.class));
        long next = Long.MAX_VALUE;
        if (ids != null && ids.length > 0) {
            JSONArray items = loadItems(ctx);
            long now = System.currentTimeMillis();
            for (int id : ids) {
                try {
                    Built b = build(ctx, id, load(ctx, id), items, now);
                    mgr.updateAppWidget(id, b.views);
                    next = Math.min(next, b.next);
                } catch (Exception ignored) {
                }
            }
        }
        schedule(ctx, next);
    }

    private static PendingIntent tickIntent(Context ctx) {
        Intent i = new Intent(ctx, CountdownWidget.class).setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    private static void schedule(Context ctx, long when) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = tickIntent(ctx);
        am.cancel(pi);
        if (when == Long.MAX_VALUE) return;
        // RTC (not RTC_WAKEUP): never wakes the phone; a missed tick is delivered when the screen turns on
        try {
            am.setExact(AlarmManager.RTC, when, pi);
        } catch (SecurityException e) {
            am.set(AlarmManager.RTC, when, pi);
        }
    }

    // ---------- drawing ----------

    /** The countdown with this id, or (if "" or deleted) the soonest one still to come. */
    static JSONObject pick(JSONArray items, String id, long now) {
        if (id != null && id.length() > 0) {
            for (int n = 0; n < items.length(); n++) {
                JSONObject it = items.optJSONObject(n);
                if (it != null && id.equals(it.optString("id"))) return it;
            }
        }
        JSONObject best = null;
        for (int n = 0; n < items.length(); n++) {
            JSONObject it = items.optJSONObject(n);
            if (it == null) continue;
            long t = it.optLong("target", 0);
            if (t > now && (best == null || t < best.optLong("target", 0))) best = it;
        }
        return best;
    }

    static int parseColor(String s, int fallback) {
        try {
            return Color.parseColor(s);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static boolean isLight(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255 > 0.6;
    }

    private static String num(long n) {
        return String.format(Locale.getDefault(), "%,d", n);
    }

    private static String two(long n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private static String plural(long n, String one) {
        return n == 1 ? one : one + "s";
    }

    static boolean liveSupported() {
        return Build.VERSION.SDK_INT >= 24;   // Chronometer.setCountDown
    }

    static Built build(Context ctx, int widgetId, Cfg cfg, JSONArray items, long now) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_countdown);
        JSONObject it = pick(items, cfg.item, now);

        // ---- colors & background ----
        int accent = parseColor(cfg.color.length() > 0 ? cfg.color : (it != null ? it.optString("color") : ""), 0xff7c9cff);
        int bg, fg, muted, numColor;
        if ("light".equals(cfg.theme)) {
            bg = 0xffffffff; fg = 0xff14161c; muted = 0xff5d6678; numColor = accent;
        } else if ("black".equals(cfg.theme)) {
            bg = 0xff000000; fg = 0xfff2f4f8; muted = 0xff8a93a5; numColor = accent;
        } else if ("color".equals(cfg.theme)) {
            bg = accent;
            fg = isLight(accent) ? 0xff0b0d12 : 0xffffffff;
            muted = (fg & 0x00ffffff) | 0xb0000000;
            numColor = fg;
        } else {
            bg = 0xff161a24; fg = 0xfff2f4f8; muted = 0xff9aa3b5; numColor = accent;
        }
        int bgRes = cfg.corners == 0 ? R.drawable.widget_bg_0 : cfg.corners == 2 ? R.drawable.widget_bg_2 : R.drawable.widget_bg_1;
        v.setImageViewResource(R.id.w_bg, bgRes);
        v.setInt(R.id.w_bg, "setColorFilter", bg);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.max(0, Math.min(100, cfg.opacity)) * 255 / 100);

        float k = cfg.size == 0 ? 0.8f : cfg.size == 2 ? 1.3f : 1f;
        v.setTextViewTextSize(R.id.w_title, TypedValue.COMPLEX_UNIT_SP, 14 * k);
        v.setTextViewTextSize(R.id.w_unit, TypedValue.COMPLEX_UNIT_SP, 14 * k);
        v.setTextViewTextSize(R.id.w_sub, TypedValue.COMPLEX_UNIT_SP, 12 * k);
        v.setTextColor(R.id.w_title, fg);
        v.setTextColor(R.id.w_big, numColor);
        v.setTextColor(R.id.w_chrono, numColor);
        v.setTextColor(R.id.w_unit, muted);
        v.setTextColor(R.id.w_sub, muted);
        v.setViewVisibility(R.id.w_chrono, View.GONE);
        v.setViewVisibility(R.id.w_big, View.VISIBLE);
        v.setViewVisibility(R.id.w_unit, View.VISIBLE);

        // ---- tap action ----
        Intent tap;
        if ("settings".equals(cfg.tap)) {
            tap = new Intent(ctx, WidgetConfigActivity.class)
                    .setData(Uri.parse("countdown-widget://" + widgetId))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        } else {
            tap = new Intent(ctx, MainActivity.class).setAction(ACTION_OPEN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (it != null) tap.putExtra("id", it.optString("id"));
            else tap.putExtra("tab", "list");
        }
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, widgetId, tap,
                PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE));

        // ---- nothing to show ----
        if (it == null) {
            v.setViewVisibility(R.id.w_title, cfg.showName ? View.VISIBLE : View.GONE);
            v.setTextViewText(R.id.w_title, "Countdown");
            v.setTextViewTextSize(R.id.w_big, TypedValue.COMPLEX_UNIT_SP, 20 * k);
            v.setTextViewText(R.id.w_big, items.length() == 0 ? "No countdowns" : "All done");
            v.setViewVisibility(R.id.w_unit, View.GONE);
            v.setViewVisibility(R.id.w_barbox, View.GONE);
            v.setViewVisibility(R.id.w_sub, View.VISIBLE);
            v.setTextViewText(R.id.w_sub, items.length() == 0 ? "Tap to add one" : "No upcoming countdowns");
            return new Built(v, Long.MAX_VALUE);
        }

        String name = it.optString("name", "Countdown");
        long target = it.optLong("target", 0);
        long start = it.optLong("start", 0);
        if (start <= 0) start = it.optLong("created", 0);
        long r = target - now;
        long next = Long.MAX_VALUE;

        v.setViewVisibility(R.id.w_title, cfg.showName ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.w_title, name);

        // ---- progress bar ----
        double p = start > 0 && start < target ? Math.max(0, Math.min(1, (now - start) / (double) (target - start))) : (r <= 0 ? 1 : -1);
        if (cfg.showBar && p >= 0) {
            v.setViewVisibility(R.id.w_barbox, View.VISIBLE);
            v.setInt(R.id.w_track, "setColorFilter", fg);
            v.setInt(R.id.w_track, "setImageAlpha", 45);
            v.setInt(R.id.w_fill, "setColorFilter", numColor);
            v.setInt(R.id.w_fill, "setImageLevel", (int) Math.round(p * 10000));
        } else {
            v.setViewVisibility(R.id.w_barbox, View.GONE);
        }

        // ---- date line ----
        String when = DateUtils.formatDateTime(ctx, target, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR
                | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL);
        v.setViewVisibility(R.id.w_sub, cfg.showDate ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.w_sub, r > 0 ? when : "Ended " + when);

        // ---- the number ----
        String style = cfg.style;
        if ("live".equals(style) && !liveSupported()) style = "dhm";
        if ("pct".equals(style) && !(start > 0 && start < target)) style = "days";

        if (r <= 0) {
            v.setTextViewTextSize(R.id.w_big, TypedValue.COMPLEX_UNIT_SP, 26 * k);
            v.setTextViewText(R.id.w_big, "Time's up");
            v.setViewVisibility(R.id.w_unit, View.GONE);
        } else if ("live".equals(style)) {
            long d = r / DAY, rem = r % DAY;
            v.setViewVisibility(R.id.w_big, View.GONE);
            v.setViewVisibility(R.id.w_unit, View.GONE);
            v.setViewVisibility(R.id.w_chrono, View.VISIBLE);
            v.setTextViewTextSize(R.id.w_chrono, TypedValue.COMPLEX_UNIT_SP, 30 * k);
            v.setChronometer(R.id.w_chrono, SystemClock.elapsedRealtime() + rem, d > 0 ? num(d) + "d  %s" : "%s", true);
            v.setBoolean(R.id.w_chrono, "setCountDown", true);
            next = now + rem + 1;                          // the day count drops (or the end)
        } else if ("dhm".equals(style)) {
            long d = r / DAY, h = r % DAY / HOUR, m = r % HOUR / MIN;
            String t = d > 0 ? num(d) + "d " + two(h) + "h " + two(m) + "m"
                    : h > 0 ? h + "h " + two(m) + "m"
                    : m > 0 ? m + "m" : "<1m";
            v.setTextViewTextSize(R.id.w_big, TypedValue.COMPLEX_UNIT_SP, 30 * k);
            v.setTextViewText(R.id.w_big, t);
            v.setViewVisibility(R.id.w_unit, View.GONE);
            next = now + r % MIN + 1;
        } else if ("pct".equals(style)) {
            v.setTextViewTextSize(R.id.w_big, TypedValue.COMPLEX_UNIT_SP, 34 * k);
            v.setTextViewText(R.id.w_big, String.format(Locale.getDefault(), "%.1f%%", p * 100));
            v.setTextViewText(R.id.w_unit, "done");
            next = now + Math.max(MIN, Math.min(HOUR, (target - start) / 1000));
        } else {                                           // "days": the biggest whole unit
            long step, val;
            String unit;
            if (r >= DAY) { step = DAY; val = r / DAY; unit = plural(val, "day"); }
            else if (r >= HOUR) { step = HOUR; val = r / HOUR; unit = plural(val, "hour"); }
            else { step = MIN; val = r / MIN; unit = plural(val, "min"); }
            v.setTextViewTextSize(R.id.w_big, TypedValue.COMPLEX_UNIT_SP, 34 * k);
            v.setTextViewText(R.id.w_big, val == 0 ? "<1" : num(val));
            v.setTextViewText(R.id.w_unit, val == 0 ? "min left" : unit + " left");
            next = now + r % step + 1;
        }
        if (r > 0) next = Math.min(next, target + 1);       // always redraw at zero
        return new Built(v, Math.max(next, now + SEC));
    }
}
