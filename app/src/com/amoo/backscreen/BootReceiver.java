package com.amoo.backscreen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后按上次开关状态恢复常驻刷新。 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            Prefs p = new Prefs(context);
            if (p.autoRefresh) FrameService.start(context);
        } catch (Throwable ignored) {
        }
    }
}
