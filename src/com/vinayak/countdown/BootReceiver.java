package com.vinayak.countdown;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarms are wiped on reboot / clock changes, so put them back. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        Scheduler.rescheduleAll(ctx);
        CountdownWidget.updateAll(ctx);
    }
}
