package kr.oldplayer;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.RemoteControlClient;
import android.os.Bundle;
import android.util.Log;

/** 안드로이드 4.x 방식(RemoteControlClient)으로 재생 상태를 알리는 시험용 앱. 소리는 내지 않는다. */
public class Main extends Activity {
    static RemoteControlClient client;
    static boolean playing = true;
    static int track;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (client != null) return;
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        audio.requestAudioFocus(change -> Log.i("OldPlayer", "focus " + change), AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        ComponentName keys = new ComponentName(this, Keys.class);
        audio.registerMediaButtonEventReceiver(keys);
        client = new RemoteControlClient(PendingIntent.getBroadcast(this, 0, new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(keys), 0));
        client.setTransportControlFlags(RemoteControlClient.FLAG_KEY_MEDIA_PLAY_PAUSE | RemoteControlClient.FLAG_KEY_MEDIA_NEXT
                | RemoteControlClient.FLAG_KEY_MEDIA_PREVIOUS);
        client.setOnGetPlaybackPositionListener(() -> 84000);
        audio.registerRemoteControlClient(client);
        show("start");
    }

    static void show(String why) {
        Log.i("OldPlayer", why + " track=" + track + " playing=" + playing);
        if (client == null) return;
        client.editMetadata(true).putString(MediaMetadataRetriever.METADATA_KEY_TITLE, "옛 방식 시험 곡 " + (track + 1))
                .putString(MediaMetadataRetriever.METADATA_KEY_ARTIST, "시험 가수")
                .putLong(MediaMetadataRetriever.METADATA_KEY_DURATION, 222000).apply();
        client.setPlaybackState(playing ? RemoteControlClient.PLAYSTATE_PLAYING : RemoteControlClient.PLAYSTATE_PAUSED, 84000, playing ? 1f : 0f);
    }
}
