package com.android.bluetooth;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

/** 시험용 순정 재생기. 블루투스 7 다음·8 이전·3 재생/정지, 카플레이 1·2·3. 곡을 바꾸고 순정처럼 알린다. */
public class Player extends Service {
    static int song = 1;
    static boolean playing = true;

    @Override public IBinder onBind(Intent in) {
        final boolean carPlay = in.getAction().contains("CARPLAY");
        return new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel out, int flags) {
                if (code != 1) return false;
                data.enforceInterface(carPlay ? "com.hkmc.remote.media.IRemoteCarPlayService" : "com.broadcom.bt.avrcp.IBluetoothAvrcpController");
                int c = data.readInt();
                Log.i("FakeBt", (carPlay ? "carplay " : "bluetooth ") + c);
                if (c == 3) playing = !playing;
                else if (c == (carPlay ? 1 : 7)) song++;
                else if (c == (carPlay ? 2 : 8)) song--;
                sendBroadcast(new Intent(carPlay ? "com.hkmc.dipoaudio.widgetupdate" : "com.hkmc.audio.btaudio.widgetupdate")
                        .putExtra("filename", "Song " + song).putExtra("artist_name", "Artist").putExtra("playstate", playing ? 1 : 0)
                        .putExtra("audio_total_time", 200000L).putExtra("audio_current_time", 1000L));
                out.writeNoException();
                return true;
            }
        };
    }
}
