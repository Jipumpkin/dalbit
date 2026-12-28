package com.limelight.computers;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.limelight.R;

/**
 * Keeps the app alive while a pairing is waiting for the PIN, so the user can leave
 * for the PC's web page and the pairing call is not cut off in the background.
 */
public class PairingKeepAliveService extends Service {
    private static final String CHANNEL_ID = "pairing";
    private static final int NOTIFICATION_ID = 4107;

    /** Between {@link #start} and {@link #stop}. */
    private static boolean wanted;
    /** Android ends the app when a service is stopped before it has shown its notification. */
    private static boolean shown;

    public static synchronized void start(Context context) {
        wanted = true;
        shown = false;
        try {
            ContextCompat.startForegroundService(context, new Intent(context, PairingKeepAliveService.class));
        } catch (RuntimeException ignored) {
            // Not allowed to start from here: pairing still works while the app is in front
        }
    }

    public static synchronized void stop(Context context) {
        wanted = false;
        // Not up yet: it stops by itself as soon as it is
        if (shown) context.stopService(new Intent(context, PairingKeepAliveService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    getString(R.string.pcs_pair_notif_channel), NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.gl_ic_link)
                .setContentTitle(getString(R.string.pcs_pair_notif_title))
                .setContentText(getString(R.string.pcs_pair_waiting))
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (RuntimeException e) {
            stopSelf();
        }
        synchronized (PairingKeepAliveService.class) {
            shown = true;
            if (!wanted) stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
