package kr.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;

/** 곡 정보를 못 읽을 때 쓰는 방법: 핸들 버튼처럼 미디어 키를 눌렀다 뗀다. */
final class MediaKeys {
    static final int PREVIOUS = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
    static final int PLAY_PAUSE = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
    static final int NEXT = KeyEvent.KEYCODE_MEDIA_NEXT;

    static void send(Context context, int keyCode) {
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            KeyEvent event = new KeyEvent(now, now, action, keyCode, 0);
            if (Build.VERSION.SDK_INT >= 19)
                ((AudioManager) context.getSystemService(Context.AUDIO_SERVICE)).dispatchMediaKeyEvent(event);
            else
                context.sendOrderedBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, event), null);
        }
    }

    private MediaKeys() { }
}
