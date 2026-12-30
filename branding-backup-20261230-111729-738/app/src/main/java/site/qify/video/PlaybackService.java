package site.qify.video;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;

public class PlaybackService extends Service {

    private static final String CHANNEL =
        "qify_background_playback";

    private static final String STOP =
        "site.qify.video.STOP_PLAYBACK";

    public static org.mozilla.geckoview.MediaSession
        currentMedia;

    private MediaSession androidMediaSession;

    @Override
    public void onCreate() {
        super.onCreate();

        NotificationChannel channel =
            new NotificationChannel(
                CHANNEL,
                "QIFY Audio Playback",
                NotificationManager.IMPORTANCE_LOW
            );

        channel.setSound(null, null);

        NotificationManager manager =
            getSystemService(NotificationManager.class);

        manager.createNotificationChannel(channel);

        androidMediaSession = new MediaSession(
            this, "QIFY Video"
        );

        androidMediaSession.setCallback(
            new MediaSession.Callback() {

                @Override
                public void onPause() {
                    stopPlayback();
                }

                @Override
                public void onStop() {
                    stopPlayback();
                }
            }
        );

        androidMediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(
        Intent intent, int flags, int startId
    ) {

        if (intent != null && STOP.equals(intent.getAction())) {
            stopPlayback();
            return START_NOT_STICKY;
        }

        if (currentMedia == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        androidMediaSession.setPlaybackState(
            new PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_STOP
                )
                .setState(
                    PlaybackState.STATE_PLAYING,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    1.0f
                )
                .build()
        );

        Intent openApp = new Intent(this, MainActivity.class);
        openApp.setFlags(
            Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP
        );

        PendingIntent openIntent = PendingIntent.getActivity(
            this,
            0,
            openApp,
            PendingIntent.FLAG_IMMUTABLE
            | PendingIntent.FLAG_UPDATE_CURRENT
        );

        Intent stopAction = new Intent(
            this, PlaybackService.class
        );
        stopAction.setAction(STOP);

        PendingIntent stopIntent = PendingIntent.getService(
            this,
            1,
            stopAction,
            PendingIntent.FLAG_IMMUTABLE
            | PendingIntent.FLAG_UPDATE_CURRENT
        );

        Notification notification =
            new Notification.Builder(this, CHANNEL)
                .setContentTitle("QIFY Video")
                .setContentText("Audio playback active")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(
                    new Notification.Action.Builder(
                        android.R.drawable.ic_media_pause,
                        "Stop",
                        stopIntent
                    ).build()
                )
                .setStyle(
                    new Notification.MediaStyle()
                        .setMediaSession(
                            androidMediaSession.getSessionToken()
                        )
                        .setShowActionsInCompactView(0)
                )
                .build();

        startForeground(2001, notification);

        return START_NOT_STICKY;
    }

    private void stopPlayback() {

        if (currentMedia != null && currentMedia.isActive()) {
            currentMedia.pause();
        }

        currentMedia = null;

        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopPlayback();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {

        if (androidMediaSession != null) {
            androidMediaSession.setActive(false);
            androidMediaSession.release();
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}