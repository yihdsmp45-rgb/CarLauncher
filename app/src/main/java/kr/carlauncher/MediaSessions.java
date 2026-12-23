package kr.carlauncher;

import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;

/** 안드로이드 5.0 이상에서 다른 앱의 재생 정보를 읽고 조작한다. 옛 버전에서는 이 클래스를 부르지 않는다. */
@TargetApi(21)
final class MediaSessions {
    private final Context context;
    private final MediaSessionManager manager;
    private final ComponentName listener;

    MediaSessions(Context context) {
        this.context = context;
        manager = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        listener = new ComponentName(context, MediaAccessService.class);
    }

    /** 재생 중인 것을 먼저, 없으면 가장 최근 것. 알림 접근이 꺼져 있으면 SecurityException. */
    private MediaController current() {
        MediaController first = null;
        for (MediaController c : manager.getActiveSessions(listener)) {
            if (isPlaying(c.getPlaybackState())) return c;
            if (first == null && c.getMetadata() != null) first = c;
        }
        return first;
    }

    NowPlaying read() {
        MediaController c = current();
        if (c == null) return null;
        NowPlaying now = new NowPlaying();
        PackageManager pm = context.getPackageManager();
        try {
            now.source = pm.getApplicationLabel(pm.getApplicationInfo(c.getPackageName(), 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            now.source = null;
        }
        MediaMetadata m = c.getMetadata();
        if (m != null) {
            now.title = firstText(m, MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE);
            now.artist = firstText(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                    MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            now.durationMs = Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
        }
        PlaybackState s = c.getPlaybackState();
        if (s != null) {
            now.playing = isPlaying(s);
            long position = s.getPosition();
            if (now.playing && s.getLastPositionUpdateTime() > 0)
                position += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            now.positionMs = Math.max(0, now.durationMs > 0 ? Math.min(position, now.durationMs) : position);
        }
        return now;
    }

    /** 조작할 재생 앱이 있으면 보내고 true. */
    boolean control(int action) {
        MediaController c = current();
        if (c == null) return false;
        MediaController.TransportControls t = c.getTransportControls();
        if (action == MediaKeys.PREVIOUS) t.skipToPrevious();
        else if (action == MediaKeys.NEXT) t.skipToNext();
        else if (isPlaying(c.getPlaybackState())) t.pause();
        else t.play();
        return true;
    }

    private static boolean isPlaying(PlaybackState s) {
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    private static String firstText(MediaMetadata m, String... keys) {
        for (String key : keys) {
            CharSequence text = m.getText(key);
            if (text != null && text.toString().trim().length() > 0) return text.toString().trim();
        }
        return null;
    }
}
