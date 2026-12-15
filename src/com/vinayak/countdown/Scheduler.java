package com.vinayak.countdown;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

/** Schedules a system alarm for every countdown that has "alert at zero" switched on. */
public final class Scheduler {
    static final String PREFS = "countdown";
    static final String ACTION = "com.vinayak.countdown.ALARM";
    private static final int FLAG_IMMUTABLE = 0x04000000; // PendingIntent.FLAG_IMMUTABLE (API 23+)

    private Scheduler() {}

    static int notifId(String id, String kind) {
        return (id + ":" + kind).hashCode();
    }

    private static PendingIntent pending(Context ctx, String id, String kind, String name, long target, String color) {
        return pending(ctx, id, kind, name, target, color, null);
    }

    private static PendingIntent pending(Context ctx, String id, String kind, String name, long target, String color, JSONObject extra) {
        Intent i = new Intent(ctx, AlarmReceiver.class);
        i.setAction(ACTION);
        i.setData(Uri.parse("countdown://" + id + "/" + kind));
        i.putExtra("id", id);
        i.putExtra("kind", kind);
        i.putExtra("name", name);
        i.putExtra("target", target);
        i.putExtra("color", color);
        if (extra != null) {
            i.putExtra("text", extra.optString("text", ""));
            i.putExtra("tab", extra.optString("tab", ""));
            i.putExtra("repeat", extra.optLong("repeat", 0));
            i.putExtra("insistent", extra.optBoolean("insistent", false));
            if (extra.has("ong")) i.putExtra("ong", extra.optString("ong"));
            JSONObject next = extra.optJSONObject("ongNext");
            if (next != null) {
                i.putExtra("ongTitle", next.optString("title", ""));
                i.putExtra("ongWhen", next.optLong("when", 0));
            }
        }
        return PendingIntent.getBroadcast(ctx, notifId(id, kind), i,
                PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    private static void setAlarm(AlarmManager am, long when, PendingIntent pi) {
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        } catch (SecurityException e) {
            // exact alarms not permitted on this device: fall back to an inexact (but doze-safe) alarm
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }

    static synchronized void rescheduleAll(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        // cancel everything scheduled last time
        String old = p.getString("scheduled", "");
        if (old.length() > 0) {
            for (String key : old.split(",")) {
                int slash = key.lastIndexOf('/');
                if (slash <= 0) continue;
                PendingIntent pi = pending(ctx, key.substring(0, slash), key.substring(slash + 1), "", 0, "");
                am.cancel(pi);
                pi.cancel();
            }
        }

        StringBuilder keys = new StringBuilder();
        long now = System.currentTimeMillis();
        try {
            JSONObject root = new JSONObject(p.getString("data", "{}"));
            JSONArray items = root.optJSONArray("items");
            if (items != null) {
                for (int n = 0; n < items.length(); n++) {
                    JSONObject it = items.getJSONObject(n);
                    if (!it.optBoolean("alert", false)) continue;
                    String id = it.optString("id");
                    String name = it.optString("name", "Countdown");
                    String color = it.optString("color", "#7c9cff");
                    long target = it.optLong("target", 0);
                    long early = it.optLong("early", 0);
                    if (target > now) {
                        setAlarm(am, target, pending(ctx, id, "zero", name, target, color));
                        keys.append(id).append("/zero,");
                    }
                    if (early > 0 && target - early > now) {
                        setAlarm(am, target - early, pending(ctx, id, "early", name, target, color));
                        keys.append(id).append("/early,");
                    }
                }
            }
            // focus sessions, timers: {id, at, title, text, color, tab, ong, ongNext}
            JSONArray alarms = root.optJSONArray("alarms");
            if (alarms != null) {
                for (int n = 0; n < alarms.length(); n++) {
                    JSONObject a = alarms.getJSONObject(n);
                    String id = a.optString("id");
                    long at = a.optLong("at", 0);
                    long repeat = a.optLong("repeat", 0);
                    if (repeat > 0) while (at <= now) at += repeat;     // daily alarms (sleep schedule)
                    if (id.length() == 0 || at <= now) continue;
                    setAlarm(am, at, pending(ctx, id, "custom", a.optString("title", "Time's up"), at, a.optString("color", "#7c9cff"), a));
                    keys.append(id).append("/custom,");
                }
            }
        } catch (Exception ignored) {
        }
        p.edit().putString("scheduled", keys.toString()).apply();
    }
}
