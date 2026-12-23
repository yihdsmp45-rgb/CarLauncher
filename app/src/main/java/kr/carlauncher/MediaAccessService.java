package kr.carlauncher;

import android.annotation.TargetApi;
import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.RemoteControlClient;
import android.media.RemoteController;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * '알림 접근' 허용 대상. 재생 정보를 읽을 자격만 얻고 알림은 쓰지 않는다.
 * 안드로이드 4.4는 이 서비스가 직접 RemoteController로 곡 정보를 받아야 한다 (5.0부터는 MediaSessions가 읽는다).
 */
@TargetApi(19)
public class MediaAccessService extends NotificationListenerService implements RemoteController.OnClientUpdateListener {
    private static MediaAccessService running;

    private RemoteController controller;
    private String title, artist;
    private long durationMs;
    private int state = RemoteControlClient.PLAYSTATE_STOPPED;

    /** 이 앱의 알림 접근이 켜져 있는지 (4.4용). */
    static boolean allowed(Context context) {
        String on = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(context.getPackageName() + "/");
    }

    /** 4.4에서 지금 곡. 곡 정보가 없으면 null. */
    static NowPlaying read() {
        MediaAccessService s = running;
        if (s == null || s.controller == null || (s.title == null && s.artist == null)) return null;
        NowPlaying now = new NowPlaying();
        now.title = s.title;
        now.artist = s.artist;
        now.durationMs = s.durationMs;
        now.playing = s.state == RemoteControlClient.PLAYSTATE_PLAYING || s.state == RemoteControlClient.PLAYSTATE_BUFFERING;
        long position = Math.max(0, s.controller.getEstimatedMediaPosition());
        now.positionMs = now.durationMs > 0 ? Math.min(position, now.durationMs) : position;
        return now;
    }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT < 19 || Build.VERSION.SDK_INT >= 21) return;
        RemoteController c = new RemoteController(this, this);
        if (((AudioManager) getSystemService(Context.AUDIO_SERVICE)).registerRemoteController(c)) {
            controller = c;
            running = this;
        }
    }

    @Override public void onDestroy() {
        if (controller != null) ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).unregisterRemoteController(controller);
        controller = null;
        if (running == this) running = null;
        super.onDestroy();
    }

    @Override public void onClientMetadataUpdate(RemoteController.MetadataEditor m) {
        title = clean(m.getString(MediaMetadataRetriever.METADATA_KEY_TITLE, null));
        artist = clean(m.getString(MediaMetadataRetriever.METADATA_KEY_ARTIST, null));
        durationMs = Math.max(0, m.getLong(MediaMetadataRetriever.METADATA_KEY_DURATION, 0));
    }

    @Override public void onClientChange(boolean clearing) {
        if (!clearing) return;
        title = artist = null;
        durationMs = 0;
        state = RemoteControlClient.PLAYSTATE_STOPPED;
    }

    @Override public void onClientPlaybackStateUpdate(int next) { state = next; }
    @Override public void onClientPlaybackStateUpdate(int next, long changedAt, long position, float speed) { state = next; }
    @Override public void onClientTransportControlUpdate(int flags) { }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { }

    private static String clean(String s) { return s == null || s.trim().length() == 0 ? null : s.trim(); }
}
