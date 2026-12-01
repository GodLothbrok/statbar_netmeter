package com.ciater.netmeter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        boolean enabled = c.getSharedPreferences(NetMeterService.PREFS, Context.MODE_PRIVATE)
                .getBoolean(NetMeterService.KEY_ENABLED, false);
        if (enabled) {
            c.startForegroundService(new Intent(c, NetMeterService.class));
        }
    }
}
