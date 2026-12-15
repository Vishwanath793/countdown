package com.vinayak.countdown;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;

import java.lang.reflect.Method;

/** Notification helpers. Compiled against API 23, so newer APIs are reached via reflection. */
final class Notif {
    static final String CH_ALERT = "countdown_alerts";
    static final String CH_RUNNING = "running_timers";
    static final long[] PATTERN = {0, 600, 300, 600, 300, 600, 300, 1000};
    private static final int FLAG_IMMUTABLE = 0x04000000;

    private Notif() {}

    static NotificationManager nm(Context ctx) {
        return (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    /** Builder on the right channel (Android 8+). alert=true: loud alarm channel; false: silent "running" channel. */
    static Notification.Builder builder(Context ctx, boolean alert, Uri sound) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Class<?> chCls = Class.forName("android.app.NotificationChannel");
                String id = alert ? CH_ALERT : CH_RUNNING;
                Object ch = chCls.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(id, alert ? "Alerts" : "Running timers", alert ? 4 : 2);
                if (alert) {
                    chCls.getMethod("setDescription", String.class).invoke(ch, "Countdowns, focus sessions and timers reaching zero");
                    chCls.getMethod("enableVibration", boolean.class).invoke(ch, true);
                    chCls.getMethod("setVibrationPattern", long[].class).invoke(ch, (Object) PATTERN);
                    chCls.getMethod("enableLights", boolean.class).invoke(ch, true);
                    AudioAttributes aa = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
                    chCls.getMethod("setSound", Uri.class, AudioAttributes.class).invoke(ch, sound, aa);
                } else {
                    chCls.getMethod("setDescription", String.class).invoke(ch, "Shows a running focus session, timer or stopwatch");
                    chCls.getMethod("setSound", Uri.class, AudioAttributes.class).invoke(ch, null, null);
                    chCls.getMethod("enableVibration", boolean.class).invoke(ch, false);
                    chCls.getMethod("setShowBadge", boolean.class).invoke(ch, false);
                }
                Method create = NotificationManager.class.getMethod("createNotificationChannel", chCls);
                create.invoke(nm(ctx), ch);
                return (Notification.Builder) Notification.Builder.class
                        .getConstructor(Context.class, String.class).newInstance(ctx, id);
            } catch (Exception ignored) {
            }
        }
        return new Notification.Builder(ctx);
    }

    static PendingIntent openApp(Context ctx, int req, String id, String tab) {
        Intent open = new Intent(ctx, MainActivity.class);
        if (id != null) open.putExtra("id", id);
        if (tab != null) open.putExtra("tab", tab);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, req, open, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    static int ongoingId(String key) {
        return ("ongoing:" + key).hashCode();
    }

    /** A silent, sticky notification with a live chronometer (counts down to / up from `when`). */
    static void showOngoing(Context ctx, String key, String title, String text, long when, boolean countDown, String tab) {
        NotificationManager nm = nm(ctx);
        if (nm == null) return;
        Notification.Builder b = builder(ctx, false, null);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(when)
                .setUsesChronometer(true)
                .setColor(0xff7c9cff)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentIntent(openApp(ctx, ongoingId(key), null, tab));
        if (text != null && text.length() > 0) b.setContentText(text);
        if (Build.VERSION.SDK_INT >= 24) {
            try {
                Notification.Builder.class.getMethod("setChronometerCountDown", boolean.class).invoke(b, countDown);
            } catch (Exception ignored) {
            }
        }
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_LOW);
        nm.notify(ongoingId(key), b.build());
    }

    static void clearOngoing(Context ctx, String key) {
        NotificationManager nm = nm(ctx);
        if (nm != null) nm.cancel(ongoingId(key));
    }
}
