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
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Home-screen widget. "Simple" shows one countdown; "Dashboard" adds a today line (focus, day/year
 * progress, bedtime), the next countdowns and today's tasks, fitting as many rows as the widget's
 * size allows. Each widget has its own look ({@link Cfg}), chosen in {@link WidgetConfigActivity}.
 * Widgets redraw only when something they show changes, using one non-waking alarm for all of them.
 */
public class CountdownWidget extends AppWidgetProvider {
    static final String ACTION_TICK = "com.vinayak.countdown.WIDGET_TICK";
    static final String ACTION_OPEN = "com.vinayak.countdown.WIDGET_OPEN";
    private static final String WPREFS = "widgets";
    private static final int FLAG_IMMUTABLE = 0x04000000;
    static final long SEC = 1000L, MIN = 60000L, HOUR = 3600000L, DAY = 86400000L;
    private static final int DANGER = 0xffff7a90;

    static final String[] COLORS = {"#7c9cff", "#4fd1a5", "#ffb84d", "#ff7a90", "#b58cff", "#4cc3f5", "#f5d547", "#ff8a5c"};

    private static final int ROWS = 4;
    private static final int[] UP_ROW = {R.id.up0, R.id.up1, R.id.up2, R.id.up3};
    private static final int[] UP_D = {R.id.up0_d, R.id.up1_d, R.id.up2_d, R.id.up3_d};
    private static final int[] UP_T = {R.id.up0_t, R.id.up1_t, R.id.up2_t, R.id.up3_t};
    private static final int[] UP_V = {R.id.up0_v, R.id.up1_v, R.id.up2_v, R.id.up3_v};
    private static final int[] TK_ROW = {R.id.tk0, R.id.tk1, R.id.tk2, R.id.tk3};
    private static final int[] TK_D = {R.id.tk0_d, R.id.tk1_d, R.id.tk2_d, R.id.tk3_d};
    private static final int[] TK_T = {R.id.tk0_t, R.id.tk1_t, R.id.tk2_t, R.id.tk3_t};
    private static final int[] TK_V = {R.id.tk0_v, R.id.tk1_v, R.id.tk2_v, R.id.tk3_v};

    /** One widget's settings. */
    static final class Cfg {
        String item = "";        // countdown id; "" = whichever is next
        String layout = "dash";  // dash | simple
        String style = "days";   // days | dhm | live | pct
        String theme = "dark";   // dark | black | light | color
        int opacity = 100;       // background opacity, 0..100
        String color = "";       // accent; "" = the countdown's own color
        int corners = 1;         // 0 square, 1 rounded, 2 round
        int size = 1;            // 0 small, 1 normal, 2 large
        boolean showName = true, showDate = true, showBar = true;
        boolean secToday = true, secUp = true, secTasks = true;                 // dashboard sections
        boolean chipFocus = true, chipDay = true, chipYear = true, chipSleep = true;  // today line
        String tap = "open";     // open | settings

        String toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("item", item).put("layout", layout).put("style", style).put("theme", theme).put("opacity", opacity)
                        .put("color", color).put("corners", corners).put("size", size)
                        .put("name", showName).put("date", showDate).put("bar", showBar)
                        .put("today", secToday).put("up", secUp).put("tasks", secTasks)
                        .put("cFocus", chipFocus).put("cDay", chipDay).put("cYear", chipYear).put("cSleep", chipSleep)
                        .put("tap", tap);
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
                c.layout = o.optString("layout", "simple");   // widgets made before 1.8 keep their look
                c.style = o.optString("style", c.style);
                c.theme = o.optString("theme", c.theme);
                c.opacity = o.optInt("opacity", c.opacity);
                c.color = o.optString("color", c.color);
                c.corners = o.optInt("corners", c.corners);
                c.size = o.optInt("size", c.size);
                c.showName = o.optBoolean("name", c.showName);
                c.showDate = o.optBoolean("date", c.showDate);
                c.showBar = o.optBoolean("bar", c.showBar);
                c.secToday = o.optBoolean("today", c.secToday);
                c.secUp = o.optBoolean("up", c.secUp);
                c.secTasks = o.optBoolean("tasks", c.secTasks);
                c.chipFocus = o.optBoolean("cFocus", c.chipFocus);
                c.chipDay = o.optBoolean("cDay", c.chipDay);
                c.chipYear = o.optBoolean("cYear", c.chipYear);
                c.chipSleep = o.optBoolean("cSleep", c.chipSleep);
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

    /** Everything the app saved: items (countdowns), todo, pomo, hist, sleep, ... */
    static JSONObject loadData(Context ctx) {
        try {
            return new JSONObject(ctx.getSharedPreferences(Scheduler.PREFS, Context.MODE_PRIVATE).getString("data", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static JSONArray items(JSONObject data) {
        JSONArray a = data.optJSONArray("items");
        return a != null ? a : new JSONArray();
    }

    /** The widget's size in dp: {width, height}, as the launcher reports it in portrait. */
    static int[] sizeDp(Context ctx, int id) {
        int w = 0, h = 0;
        try {
            Bundle o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id);
            if (o != null) {
                w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
                h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
            }
        } catch (Exception ignored) {
        }
        return new int[]{w > 0 ? w : 300, h > 0 ? h : 240};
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
            JSONObject data = loadData(ctx);
            long now = System.currentTimeMillis();
            for (int id : ids) {
                try {
                    int[] sz = sizeDp(ctx, id);
                    Built b = build(ctx, id, load(ctx, id), data, now, sz[0], sz[1]);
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

    private static PendingIntent openApp(Context ctx, int req, String id, String tab) {
        Intent i = new Intent(ctx, MainActivity.class).setAction(ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (id != null) i.putExtra("id", id);
        if (tab != null) i.putExtra("tab", tab);
        return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    // ---------- small helpers ----------

    /** The countdown with this id, or (if "" or deleted) the soonest one still to come. */
    static JSONObject pick(JSONArray items, String id, long now) {
        if (id != null && id.length() > 0) {
            for (int n = 0; n < items.length(); n++) {
                JSONObject it = items.optJSONObject(n);
                if (it != null && id.equals(it.optString("id"))) return it;
            }
        }
        List<JSONObject> up = upcoming(items, now, null);
        return up.isEmpty() ? null : up.get(0);
    }

    /** Countdowns still to come, soonest first, leaving out `skip`. */
    static List<JSONObject> upcoming(JSONArray items, long now, String skip) {
        List<JSONObject> out = new ArrayList<>();
        for (int n = 0; n < items.length(); n++) {
            JSONObject it = items.optJSONObject(n);
            if (it == null || it.optLong("target", 0) <= now) continue;
            if (skip != null && skip.equals(it.optString("id"))) continue;
            out.add(it);
        }
        Collections.sort(out, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                return Long.compare(a.optLong("target", 0), b.optLong("target", 0));
            }
        });
        return out;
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

    /** "45m", "5h 20m", "3d 4h", "120d". */
    private static String compact(long ms) {
        long d = ms / DAY, h = ms % DAY / HOUR, m = ms % HOUR / MIN;
        if (ms < MIN) return "<1m";
        if (ms < HOUR) return m + "m";
        if (ms < DAY) return h + "h " + m + "m";
        if (ms < 10 * DAY) return d + "d " + h + "h";
        return num(d) + "d";
    }

    /** When compact(target - now) next changes. */
    private static long compactNext(long now, long target) {
        long r = target - now, step = r < DAY ? MIN : r < 10 * DAY ? HOUR : DAY;
        return now + r % step + 1;
    }

    private static long midnight(long t, int addDays) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, addDays);
        return c.getTimeInMillis();
    }

    /** "2026-12-18", the app's day key. */
    private static String dayKey(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.YEAR) + "-" + two(c.get(Calendar.MONTH) + 1) + "-" + two(c.get(Calendar.DAY_OF_MONTH));
    }

    private static long keyTime(String k) {
        try {
            String[] p = k.split("-");
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
            return c.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Today at hh:mm, plus addDays. */
    private static long at(long t, String hhmm, int addDays) {
        try {
            String[] p = hhmm.split(":");
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(midnight(t, addDays));
            c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(p[0]));
            c.set(Calendar.MINUTE, Integer.parseInt(p[1]));
            return c.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean liveSupported() {
        return Build.VERSION.SDK_INT >= 24;   // Chronometer.setCountDown
    }

    private static void size(RemoteViews v, int id, float sp) {
        v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp);
    }

    // ---------- drawing ----------

    /** Colors for one widget. */
    private static final class Pal {
        int bg, fg, muted, num;
        boolean onColor;
    }

    private static Pal palette(Cfg cfg, int accent) {
        Pal p = new Pal();
        if ("light".equals(cfg.theme)) {
            p.bg = 0xffffffff; p.fg = 0xff14161c; p.muted = 0xff5d6678; p.num = accent;
        } else if ("black".equals(cfg.theme)) {
            p.bg = 0xff000000; p.fg = 0xfff2f4f8; p.muted = 0xff8a93a5; p.num = accent;
        } else if ("color".equals(cfg.theme)) {
            p.bg = accent;
            p.fg = isLight(accent) ? 0xff0b0d12 : 0xffffffff;
            p.muted = (p.fg & 0x00ffffff) | 0xb0000000;
            p.num = p.fg;
            p.onColor = true;
        } else {
            p.bg = 0xff161a24; p.fg = 0xfff2f4f8; p.muted = 0xff9aa3b5; p.num = accent;
        }
        return p;
    }

    static Built build(Context ctx, int widgetId, Cfg cfg, JSONObject data, long now, int wDp, int hDp) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_countdown);
        JSONArray items = items(data);
        JSONObject it = pick(items, cfg.item, now);
        int accent = parseColor(cfg.color.length() > 0 ? cfg.color : (it != null ? it.optString("color") : ""), 0xff7c9cff);
        Pal pal = palette(cfg, accent);
        float k = cfg.size == 0 ? 0.85f : cfg.size == 2 ? 1.2f : 1f;
        boolean dash = "dash".equals(cfg.layout);

        // background
        int bgRes = cfg.corners == 0 ? R.drawable.widget_bg_0 : cfg.corners == 2 ? R.drawable.widget_bg_2 : R.drawable.widget_bg_1;
        v.setImageViewResource(R.id.w_bg, bgRes);
        v.setInt(R.id.w_bg, "setColorFilter", pal.bg);
        v.setInt(R.id.w_bg, "setImageAlpha", Math.max(0, Math.min(100, cfg.opacity)) * 255 / 100);

        // tap on the countdown part
        PendingIntent heroTap;
        if ("settings".equals(cfg.tap)) {
            Intent i = new Intent(ctx, WidgetConfigActivity.class)
                    .setData(Uri.parse("countdown-widget://" + widgetId))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            heroTap = PendingIntent.getActivity(ctx, widgetId, i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
        } else {
            heroTap = openApp(ctx, widgetId * 16, it != null ? it.optString("id") : null, it != null ? null : "list");
        }
        v.setOnClickPendingIntent(R.id.w_root, heroTap);

        float[] heroH = new float[1];
        long next = hero(ctx, v, cfg, it, items.length(), pal, k, now, heroH);

        v.setViewVisibility(R.id.w_stats, View.GONE);
        v.setViewVisibility(R.id.up_box, View.GONE);
        v.setViewVisibility(R.id.tk_box, View.GONE);
        if (!dash) return new Built(v, Math.max(next, now + SEC));

        // ---- dashboard: fit sections into the space under the countdown ----
        // heights in dp, measured on a Pixel 6 (1.03 = small safety margin: overflowing would clip the countdown)
        float avail = hDp - 28 - heroH[0] * 1.03f;
        float rowH = (18.5f * k + 3) * 1.03f, headH = (13 * k + 12) * 1.03f, statH = (16 * k + 10) * 1.03f;

        if (cfg.secToday) {
            CharSequence line = todayLine(data, cfg, pal, k, now, wDp);
            if (line != null && avail >= statH) {
                avail -= statH;
                v.setViewVisibility(R.id.w_stats, View.VISIBLE);
                size(v, R.id.w_stats, 12 * k);
                v.setTextColor(R.id.w_stats, pal.muted);
                v.setTextViewText(R.id.w_stats, line);
                v.setOnClickPendingIntent(R.id.w_stats, openApp(ctx, widgetId * 16 + 1, null, "progress"));
                next = Math.min(next, now + MIN - now % MIN + 50);
            }
        }

        List<JSONObject> up = cfg.secUp ? upcoming(items, now, it != null ? it.optString("id") : null) : new ArrayList<JSONObject>();
        List<Task> tasks = cfg.secTasks ? tasks(data, now) : new ArrayList<Task>();
        int[] want = {up.size(), cfg.secTasks ? Math.max(1, tasks.size()) : 0};
        int[] rows = {0, 0};
        // overdue / due-today tasks matter most: give Tasks room first, else Up next first
        boolean urgent = !tasks.isEmpty() && tasks.get(0).cat <= 1;
        int[] order = urgent ? new int[]{1, 0} : new int[]{0, 1};
        for (int s : order) {
            if (want[s] > 0 && avail >= headH + rowH) { rows[s] = 1; avail -= headH + rowH; }
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (int s : order) {
                if (rows[s] > 0 && rows[s] < Math.min(ROWS, want[s]) && avail >= rowH) { rows[s]++; avail -= rowH; grew = true; }
            }
        }

        if (rows[0] > 0) {
            v.setViewVisibility(R.id.up_box, View.VISIBLE);
            int hidden = up.size() - rows[0];
            header(v, R.id.up_h, R.id.up_hr, "UP NEXT", hidden > 0 ? "+" + hidden + " more" : "", pal, k);
            for (int n = 0; n < ROWS; n++) {
                if (n >= rows[0]) { v.setViewVisibility(UP_ROW[n], View.GONE); continue; }
                JSONObject u = up.get(n);
                long t = u.optLong("target", 0);
                int c = pal.onColor ? pal.fg : parseColor(u.optString("color"), accent);
                row(v, UP_ROW[n], UP_D[n], UP_T[n], UP_V[n], "●", c, u.optString("name", "Countdown"), compact(t - now), c, pal, k);
                v.setOnClickPendingIntent(UP_ROW[n], openApp(ctx, widgetId * 16 + 2 + n, u.optString("id"), null));
                next = Math.min(next, compactNext(now, t));
            }
        }

        if (rows[1] > 0) {
            int late = 0, today = 0;
            for (Task t : tasks) { if (t.cat == 0) late++; else if (t.cat == 1) today++; }
            SpannableStringBuilder right = new SpannableStringBuilder();
            if (late > 0) {
                right.append(late + " overdue");
                right.setSpan(new ForegroundColorSpan(pal.onColor ? pal.fg : DANGER), 0, right.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (pal.onColor) right.setSpan(new StyleSpan(Typeface.BOLD), 0, right.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (today > 0) right.append(late > 0 ? " · " : "").append(today + " today");
            if (late + today == 0 && !tasks.isEmpty()) right.append("nothing due today");
            v.setViewVisibility(R.id.tk_box, View.VISIBLE);
            header(v, R.id.tk_h, R.id.tk_hr, "TASKS", "", pal, k);
            v.setTextViewText(R.id.tk_hr, right);
            for (int n = 0; n < ROWS; n++) {
                if (n >= rows[1]) { v.setViewVisibility(TK_ROW[n], View.GONE); continue; }
                if (tasks.isEmpty()) {
                    row(v, TK_ROW[n], TK_D[n], TK_T[n], TK_V[n], "✓", pal.num, "All clear", "", pal.muted, pal, k);
                    continue;
                }
                Task t = tasks.get(n);
                int vc = t.cat == 0 && !pal.onColor ? DANGER : pal.muted;
                row(v, TK_ROW[n], TK_D[n], TK_T[n], TK_V[n], t.imp ? "★" : "○",
                        pal.onColor ? pal.fg : t.color, t.title, t.label(ctx, now), vc, pal, k);
            }
            v.setOnClickPendingIntent(R.id.tk_box, openApp(ctx, widgetId * 16 + 7, null, "tasks"));
            next = Math.min(next, midnight(now, 1) + 1000);
        }
        return new Built(v, Math.max(next, now + SEC));
    }

    /** The big countdown at the top. Returns when it next changes; heightOut[0] = its height in dp. */
    private static long hero(Context ctx, RemoteViews v, Cfg cfg, JSONObject it, int count, Pal pal, float k, long now, float[] heightOut) {
        size(v, R.id.w_title, 14 * k);
        size(v, R.id.w_unit, 14 * k);
        size(v, R.id.w_sub, 12 * k);
        v.setTextColor(R.id.w_title, pal.fg);
        v.setTextColor(R.id.w_big, pal.num);
        v.setTextColor(R.id.w_chrono, pal.num);
        v.setTextColor(R.id.w_unit, pal.muted);
        v.setTextColor(R.id.w_sub, pal.muted);
        v.setViewVisibility(R.id.w_chrono, View.GONE);
        v.setViewVisibility(R.id.w_big, View.VISIBLE);
        v.setViewVisibility(R.id.w_unit, View.VISIBLE);
        v.setViewVisibility(R.id.w_title, cfg.showName ? View.VISIBLE : View.GONE);
        float h = cfg.showName ? 19 * k : 0;

        if (it == null) {
            v.setTextViewText(R.id.w_title, "Countdown");
            size(v, R.id.w_big, 20 * k);
            v.setTextViewText(R.id.w_big, count == 0 ? "No countdowns" : "All done");
            v.setViewVisibility(R.id.w_unit, View.GONE);
            v.setViewVisibility(R.id.w_barbox, View.GONE);
            v.setViewVisibility(R.id.w_sub, View.VISIBLE);
            v.setTextViewText(R.id.w_sub, count == 0 ? "Tap to add one" : "No upcoming countdowns");
            heightOut[0] = h + 24 * k + 16 * k + 6;
            return Long.MAX_VALUE;
        }

        String name = it.optString("name", "Countdown");
        long target = it.optLong("target", 0);
        long start = it.optLong("start", 0);
        if (start <= 0) start = it.optLong("created", 0);
        long r = target - now;
        long next = Long.MAX_VALUE;
        v.setTextViewText(R.id.w_title, name);

        // progress bar
        double p = start > 0 && start < target ? Math.max(0, Math.min(1, (now - start) / (double) (target - start))) : (r <= 0 ? 1 : -1);
        if (cfg.showBar && p >= 0) {
            v.setViewVisibility(R.id.w_barbox, View.VISIBLE);
            v.setInt(R.id.w_track, "setColorFilter", pal.fg);
            v.setInt(R.id.w_track, "setImageAlpha", 45);
            v.setInt(R.id.w_fill, "setColorFilter", pal.num);
            v.setInt(R.id.w_fill, "setImageLevel", (int) Math.round(p * 10000));
            h += 14;
        } else {
            v.setViewVisibility(R.id.w_barbox, View.GONE);
        }

        // date line
        String when = DateUtils.formatDateTime(ctx, target, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR
                | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL);
        v.setViewVisibility(R.id.w_sub, cfg.showDate ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.w_sub, r > 0 ? when : "Ended " + when);
        if (cfg.showDate) h += 16 * k + 6;

        // the number
        String style = cfg.style;
        if ("live".equals(style) && !liveSupported()) style = "dhm";
        if ("pct".equals(style) && !(start > 0 && start < target)) style = "days";
        float big;

        if (r <= 0) {
            big = 26;
            v.setTextViewText(R.id.w_big, "Time's up");
            v.setViewVisibility(R.id.w_unit, View.GONE);
        } else if ("live".equals(style)) {
            big = 30;
            long d = r / DAY, rem = r % DAY;
            v.setViewVisibility(R.id.w_big, View.GONE);
            v.setViewVisibility(R.id.w_unit, View.GONE);
            v.setViewVisibility(R.id.w_chrono, View.VISIBLE);
            size(v, R.id.w_chrono, big * k);
            v.setChronometer(R.id.w_chrono, SystemClock.elapsedRealtime() + rem, d > 0 ? num(d) + "d  %s" : "%s", true);
            v.setBoolean(R.id.w_chrono, "setCountDown", true);
            next = now + rem + 1;                          // the day count drops (or the end)
        } else if ("dhm".equals(style)) {
            big = 30;
            long d = r / DAY, hh = r % DAY / HOUR, m = r % HOUR / MIN;
            String t = d > 0 ? num(d) + "d " + two(hh) + "h " + two(m) + "m"
                    : hh > 0 ? hh + "h " + two(m) + "m"
                    : m > 0 ? m + "m" : "<1m";
            v.setTextViewText(R.id.w_big, t);
            v.setViewVisibility(R.id.w_unit, View.GONE);
            next = now + r % MIN + 1;
        } else if ("pct".equals(style)) {
            big = 34;
            v.setTextViewText(R.id.w_big, String.format(Locale.getDefault(), "%.1f%%", p * 100));
            v.setTextViewText(R.id.w_unit, "done");
            next = now + Math.max(MIN, Math.min(HOUR, (target - start) / 1000));
        } else {                                           // "days": the biggest whole unit
            big = 34;
            long step, val;
            String unit;
            if (r >= DAY) { step = DAY; val = r / DAY; unit = plural(val, "day"); }
            else if (r >= HOUR) { step = HOUR; val = r / HOUR; unit = plural(val, "hour"); }
            else { step = MIN; val = r / MIN; unit = plural(val, "min"); }
            v.setTextViewText(R.id.w_big, val == 0 ? "<1" : num(val));
            v.setTextViewText(R.id.w_unit, val == 0 ? "min left" : unit + " left");
            next = now + r % step + 1;
        }
        size(v, R.id.w_big, big * k);
        h += big * k * 1.18f;
        heightOut[0] = h;
        if (r > 0) next = Math.min(next, target + 1);       // always redraw at zero
        return next;
    }

    private static void header(RemoteViews v, int hId, int rId, String left, String right, Pal pal, float k) {
        size(v, hId, 11 * k);
        size(v, rId, 11 * k);
        v.setTextColor(hId, pal.muted);
        v.setTextColor(rId, pal.muted);
        v.setTextViewText(hId, left);
        v.setTextViewText(rId, right);
    }

    private static void row(RemoteViews v, int rowId, int dId, int tId, int vId, String dot, int dotColor,
                            String title, String value, int valueColor, Pal pal, float k) {
        v.setViewVisibility(rowId, View.VISIBLE);
        size(v, dId, 13 * k);
        size(v, tId, 13 * k);
        size(v, vId, 13 * k);
        v.setTextColor(dId, dotColor);
        v.setTextColor(tId, pal.fg);
        v.setTextColor(vId, valueColor);
        v.setTextViewText(dId, dot);
        v.setTextViewText(tId, title);
        v.setTextViewText(vId, value);
    }

    // ---------- today line: focus · day · year · sleep ----------

    private static CharSequence todayLine(JSONObject data, Cfg cfg, Pal pal, float k, long now, int wDp) {
        List<String[]> chips = new ArrayList<>();   // {label, value}
        if (cfg.chipFocus) {
            JSONObject pomo = data.optJSONObject("pomo");
            if (pomo == null) pomo = new JSONObject();
            long end = pomo.optLong("end", 0);
            if ("running".equals(pomo.optString("status")) && end > now) {
                chips.add(new String[]{"focus".equals(pomo.optString("phase", "focus")) ? "Focusing" : "Break", compact(end - now) + " left"});
            } else {
                long since = midnight(now, 0), min = 0;
                int n = 0;
                JSONArray hist = data.optJSONArray("hist");
                if (hist != null) {
                    for (int i = 0; i < hist.length(); i++) {
                        JSONObject e = hist.optJSONObject(i);
                        if (e != null && e.optLong("t", 0) >= since) { min += e.optLong("min", 0); n++; }
                    }
                }
                String m = min >= 60 ? (min / 60) + "h " + (min % 60) + "m" : min + "m";
                chips.add(new String[]{"Focus", m + " " + n + "/" + pomo.optInt("goal", 8)});
            }
        }
        if (cfg.chipDay) {
            long a = midnight(now, 0), b = midnight(now, 1);
            chips.add(new String[]{"Day", (int) ((now - a) * 100 / (b - a)) + "%"});
        }
        if (cfg.chipYear) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(now);
            int y = c.get(Calendar.YEAR);
            c.clear();
            c.set(y, 0, 1);
            long a = c.getTimeInMillis();
            c.set(y + 1, 0, 1);
            long b = c.getTimeInMillis();
            chips.add(new String[]{String.valueOf(y), String.format(Locale.getDefault(), "%.1f%%", (now - a) * 100.0 / (b - a))});
        }
        if (cfg.chipSleep) {
            JSONObject s = data.optJSONObject("sleep");
            String bedS = s != null ? s.optString("bed", "23:00") : "23:00";
            String wakeS = s != null ? s.optString("wake", "07:00") : "07:00";
            if (!bedS.equals(wakeS)) {
                long bed = at(now, bedS, 0);
                if (bed > now) bed = at(now, bedS, -1);               // most recent bedtime
                long wake = at(bed, wakeS, 0);
                if (wake <= bed) wake = at(bed, wakeS, 1);
                if (now < wake) chips.add(new String[]{"Wake in", compact(wake - now)});
                else chips.add(new String[]{"Bed in", compact(at(bed, bedS, 1) - now)});
            }
        }
        if (chips.isEmpty()) return null;

        // drop chips from the end until the line fits the widget's width
        float perChar = 6.4f * k, room = wDp - 28;
        while (chips.size() > 1) {
            int chars = 0;
            for (String[] c : chips) chars += c[0].length() + c[1].length() + 1;
            chars += (chips.size() - 1) * 3;
            if (chars * perChar <= room) break;
            chips.remove(chips.size() - 1);
        }

        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < chips.size(); i++) {
            if (i > 0) sb.append("  ·  ");
            sb.append(chips.get(i)[0]).append(' ');
            int st = sb.length();
            sb.append(chips.get(i)[1]);
            sb.setSpan(new ForegroundColorSpan(pal.fg), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    // ---------- tasks ----------

    static final class Task {
        String title;
        int cat;          // 0 overdue, 1 today, 2 my day, 3 important, 4 due this week
        long sortKey, remind;
        String due;
        boolean imp;
        int color;

        String label(Context ctx, long now) {
            if (cat == 0) return "Overdue";
            if (remind > now && dayKey(remind).equals(dayKey(now))) {
                return DateFormat.getTimeFormat(ctx).format(new java.util.Date(remind));
            }
            if (cat == 1) return "Today";
            if (cat == 2) return "My Day";
            if (due != null && due.length() > 0) {
                long d = keyTime(due);
                if (d == midnight(now, 1)) return "Tomorrow";
                return DateUtils.formatDateTime(ctx, d, DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY);
            }
            return "";
        }
    }

    /** Open tasks worth seeing now: overdue, due today, My Day, important, then due this week. */
    static List<Task> tasks(JSONObject data, long now) {
        List<Task> out = new ArrayList<>();
        JSONObject todo = data.optJSONObject("todo");
        if (todo == null) return out;
        JSONArray all = todo.optJSONArray("tasks");
        if (all == null) return out;
        JSONArray lists = todo.optJSONArray("lists");
        String today = dayKey(now), week = dayKey(midnight(now, 7));
        for (int n = 0; n < all.length(); n++) {
            JSONObject t = all.optJSONObject(n);
            if (t == null || t.optBoolean("done", false)) continue;
            Task x = new Task();
            x.title = t.optString("title", "");
            x.due = t.isNull("due") ? "" : t.optString("due", "");
            x.remind = t.optLong("remind", 0);
            x.imp = t.optBoolean("imp", false);
            String myDay = t.isNull("myDay") ? "" : t.optString("myDay", "");
            boolean remindToday = x.remind > 0 && dayKey(x.remind).equals(today);
            if (x.due.length() > 0 && x.due.compareTo(today) < 0) x.cat = 0;
            else if (today.equals(x.due) || remindToday) x.cat = 1;
            else if (today.equals(myDay)) x.cat = 2;
            else if (x.imp) x.cat = 3;
            else if (x.due.length() > 0 && x.due.compareTo(week) <= 0) x.cat = 4;
            else continue;
            long when = x.remind > 0 ? x.remind : x.due.length() > 0 ? keyTime(x.due) : t.optLong("created", 0);
            x.sortKey = when;
            x.color = 0xff7c9cff;
            String list = t.optString("list", "");
            if (lists != null) {
                for (int i = 0; i < lists.length(); i++) {
                    JSONObject l = lists.optJSONObject(i);
                    if (l != null && list.equals(l.optString("id"))) x.color = parseColor(l.optString("color"), x.color);
                }
            }
            out.add(x);
        }
        Collections.sort(out, new Comparator<Task>() {
            public int compare(Task a, Task b) {
                if (a.cat != b.cat) return a.cat - b.cat;
                return Long.compare(a.sortKey, b.sortKey);
            }
        });
        return out;
    }
}
