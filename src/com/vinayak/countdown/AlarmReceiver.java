package com.vinayak.countdown;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import java.text.DateFormat;
import java.util.Date;

/**
 * Fires when a countdown reaches zero / its early reminder, or when a focus session or timer ends.
 * If the app is on screen, the in-app alert handles it instead of a notification.
 */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String id = intent.getStringExtra("id");
        String kind = intent.getStringExtra("kind");
        if (id == null || kind == null) return;
        String name = intent.getStringExtra("name");
        if (name == null || name.length() == 0) name = "Countdown";
        long target = intent.getLongExtra("target", 0);
        String tab = intent.getStringExtra("tab");
        int color;
        try { color = Color.parseColor(intent.getStringExtra("color")); } catch (Exception e) { color = 0xff7c9cff; }

        if ("custom".equals(kind)) {
            // focus / timer: swap the "running" notification for the next auto-started phase, if any
            String ong = intent.getStringExtra("ong");
            if (ong != null) {
                Notif.clearOngoing(ctx, ong);
                String nextTitle = intent.getStringExtra("ongTitle");
                long nextWhen = intent.getLongExtra("ongWhen", 0);
                if (nextTitle != null && nextWhen > System.currentTimeMillis()) {
                    Notif.showOngoing(ctx, ong, nextTitle, "Ends at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(nextWhen)),
                            nextWhen, true, tab);
                }
            }
        }
        // repeating alarms (sleep schedule): queue tomorrow's occurrence
        if (intent.getLongExtra("repeat", 0) > 0) Scheduler.rescheduleAll(ctx);
        if (MainActivity.foreground && !"early".equals(kind)) return;

        NotificationManager nm = Notif.nm(ctx);
        if (nm == null) return;
        Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);

        String title, text;
        if ("zero".equals(kind)) {
            title = "⏰ Time's up!";
            text = name + " has reached zero.";
        } else if ("early".equals(kind)) {
            title = "Reminder: " + name;
            text = "Ends " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(new Date(target));
        } else {
            title = name;
            text = intent.getStringExtra("text");
            if (text == null) text = "";
        }

        Notification.Builder b = Notif.builder(ctx, true, sound);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setColor(color)
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(Notif.openApp(ctx, Scheduler.notifId(id, kind), "custom".equals(kind) ? null : id, tab))
                .setWhen(target)
                .setShowWhen(true);
        if (Build.VERSION.SDK_INT < 26) {
            b.setPriority(Notification.PRIORITY_MAX)
                    .setSound(sound, AudioManager.STREAM_ALARM)
                    .setVibrate(Notif.PATTERN)
                    .setLights(color, 800, 800);
        }
        Notification n = b.build();
        if (intent.getBooleanExtra("insistent", false)) n.flags |= Notification.FLAG_INSISTENT;  // wake-up alarm keeps ringing
        nm.notify(Scheduler.notifId(id, kind), n);
    }
}
