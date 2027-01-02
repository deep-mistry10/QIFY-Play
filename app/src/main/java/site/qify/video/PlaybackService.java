package site.qify.video;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import java.lang.ref.WeakReference;

public class PlaybackService extends Service {

    // QIFY_BACKGROUND_AUTOPLAY_251
    private static final String CHANNEL = "qify_background_playback";
    private static final String STOP = "site.qify.video.STOP_PLAYBACK";
    public static org.mozilla.geckoview.MediaSession currentMedia;

    private static WeakReference<MainActivity> owner = new WeakReference<>(null);
    private static PlaybackService activeService;
    private static boolean transitioning;
    private MediaSession androidMediaSession;
    private boolean foreground;

    static void attachActivity(MainActivity activity) {
        owner = new WeakReference<>(activity);
    }

    static void detachActivity(MainActivity activity) {
        if (owner.get() == activity) owner.clear();
    }

    static boolean markPlaying() {
        transitioning = false;
        if (activeService != null && activeService.foreground) {
            activeService.refreshNotification();
            return true;
        }
        return false;
    }

    static void markTransition() {
        transitioning = true;
        if (activeService != null && activeService.foreground) {
            activeService.refreshNotification();
        }
    }

    static void clearMedia() {
        currentMedia = null;
        transitioning = false;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        activeService = this;

        NotificationChannel channel = new NotificationChannel(
            CHANNEL, "QIFY Audio Playback", NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);

        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);

        androidMediaSession = new MediaSession(this, "QIFY Play");
        androidMediaSession.setCallback(new MediaSession.Callback() {
            @Override public void onPause() { stopPlayback(); }
            @Override public void onStop() { stopPlayback(); }
        });
        androidMediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            stopPlayback();
            return START_NOT_STICKY;
        }

        if (currentMedia == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        refreshNotification();
        return START_NOT_STICKY;
    }

    private void refreshNotification() {
        if (androidMediaSession == null || currentMedia == null) return;
        androidMediaSession.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP)
            .setState(transitioning ? PlaybackState.STATE_BUFFERING : PlaybackState.STATE_PLAYING,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN, transitioning ? 0.0f : 1.0f)
            .build());

        Intent openApp = new Intent(this, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(this, 0, openApp,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent stopAction = new Intent(this, PlaybackService.class);
        stopAction.setAction(STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 1, stopAction,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification notification = new Notification.Builder(this, CHANNEL)
            .setContentTitle("QIFY Play")
            .setContentText(transitioning ? "Waiting for playback to continue" : "Audio playback active")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(new Notification.Action.Builder(
                android.R.drawable.ic_media_pause, "Stop", stopIntent).build())
            .setStyle(new Notification.MediaStyle()
                .setMediaSession(androidMediaSession.getSessionToken())
                .setShowActionsInCompactView(0))
            .build();

        if (!foreground) {
            startForeground(2001, notification);
            foreground = true;
        } else {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.notify(2001, notification);
        }
    }

    private void stopPlayback() {
        org.mozilla.geckoview.MediaSession media = currentMedia;
        clearMedia();

        try {
            if (media != null && media.isActive()) media.pause();
        } catch (RuntimeException e) {
            android.util.Log.w("QIFYPlayback", "Could not pause media", e);
        } finally {
            MainActivity activity = owner.get();
            if (activity != null) activity.onPlaybackStoppedByUser();

            foreground = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopPlayback();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        foreground = false;
        if (activeService == this) activeService = null;

        if (androidMediaSession != null) {
            androidMediaSession.setActive(false);
            androidMediaSession.release();
            androidMediaSession = null;
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}