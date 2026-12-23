package kr.fakeplayer;

import android.app.Activity;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.util.Log;

/** 소리 없이 재생 상태만 알리는 시험용 앱. 런처의 곡 표시·제어를 확인할 때 쓴다. */
public class Main extends Activity {
    private static final String[] TITLES = {"첫 번째 시험 곡", "아주 길어서 화면을 넘어가는 두 번째 시험 곡 제목입니다 끝까지 보이지 않아야 합니다", "세 번째 시험 곡"};
    private static MediaSession session;
    private static int track;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (session != null) return;
        session = new MediaSession(getApplicationContext(), "fake");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { show(true, "play"); }
            @Override public void onPause() { show(false, "pause"); }
            @Override public void onSkipToNext() { track = (track + 1) % TITLES.length; show(true, "next"); }
            @Override public void onSkipToPrevious() { track = (track + TITLES.length - 1) % TITLES.length; show(true, "previous"); }
        });
        show(true, "start");
        session.setActive(true);
    }

    private static void show(boolean playing, String why) {
        Log.i("FakePlayer", why + " track=" + track);
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, TITLES[track])
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "시험 가수").putLong(MediaMetadata.METADATA_KEY_DURATION, 222000).build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 84000, playing ? 1f : 0f).build());
    }
}
