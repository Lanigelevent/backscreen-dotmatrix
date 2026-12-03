package com.amoo.backscreen;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * 钥匙组件安装会话的结果回调（见 KeyHost.sessionInstall）。
 *
 * 本 ROM 对接收器里的 startActivity 一律静默拦截（后台启动限制），所以：
 * - PENDING：发一条通知，点通知拉起系统确认框（通知点击不受限制）；
 *   MainActivity 同时在前台轮询 pendingConfirm，应用开着时确认框直接弹出。
 * - SUCCESS：尽量直接拉起钥匙组件完成登记；拉不动就发通知引导。
 */
public class InstallStatus extends BroadcastReceiver {

    public static final String ACTION = "com.amoo.backscreen.INSTALL_STATUS";
    private static final String CH = "install";
    private static final int NID_CONFIRM = 3004;
    private static final int NID_REGISTER = 3005;

    /** 待用户确认的安装意图：MainActivity 前台轮询消费，或点通知拉起。 */
    public static volatile Intent pendingConfirm = null;

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE);
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            BackScreen.log(context, "install status=" + status + " msg=" + msg);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) return;
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                pendingConfirm = confirm;
                notifyNow(context, NID_CONFIRM,
                        Str.t("点此完成钥匙组件安装"),
                        confirm);
                return;
            }
            if (status == PackageInstaller.STATUS_SUCCESS) {
                Toast.makeText(context, Str.t("登记完成"), Toast.LENGTH_LONG).show();
                if (!KeyHost.launch(context)) {
                    notifyNow(context, NID_REGISTER,
                            Str.t("点此打开钥匙组件完成登记"),
                            launchIntent(context));
                }
            } else {
                Toast.makeText(context,
                        Str.t("组件释放失败，请重试") + (msg == null ? "" : " (" + msg + ")"),
                        Toast.LENGTH_LONG).show();
            }
        } catch (Throwable t) {
            BackScreen.log(context, "install status handler fail: " + t);
        }
    }

    private static Intent launchIntent(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(KeyHost.PKG);
            if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return i;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void notifyNow(Context c, int id, String text, Intent tap) {
        try {
            NotificationManager nm = (NotificationManager)
                    c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CH,
                    Str.t("组件安装"), NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
            Notification.Builder b = new Notification.Builder(c, CH)
                    .setContentTitle(Str.t("背屏工坊"))
                    .setContentText(text)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setAutoCancel(true);
            if (tap != null) {
                b.setContentIntent(PendingIntent.getActivity(
                        c, id, tap,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            nm.notify(id, b.build());
        } catch (Throwable ignored) {
        }
    }
}
