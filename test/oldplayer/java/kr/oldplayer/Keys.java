package kr.oldplayer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

public class Keys extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        KeyEvent e = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (e == null || e.getAction() != KeyEvent.ACTION_DOWN) return;
        if (e.getKeyCode() == KeyEvent.KEYCODE_MEDIA_NEXT) { Main.track++; Main.playing = true; Main.show("next"); }
        else if (e.getKeyCode() == KeyEvent.KEYCODE_MEDIA_PREVIOUS) { Main.track = Math.max(0, Main.track - 1); Main.playing = true; Main.show("previous"); }
        else if (e.getKeyCode() == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) { Main.playing = !Main.playing; Main.show("play/pause"); }
        else Main.show("other key " + e.getKeyCode());
    }
}
