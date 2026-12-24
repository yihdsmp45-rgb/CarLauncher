package kr.carlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import java.util.Locale;

/** 순정 재생기가 순정 홈의 위젯에 알리는 곡 정보를 같이 받는다. 모두 화면 스레드에서 쓴다. */
final class CarSongs extends BroadcastReceiver {
    static final int RADIO_FM = 2, RADIO_FM2 = 3, RADIO_AM = 4, BLUETOOTH = 0x36;
    private static final String TAIL = ".widgetupdate", RADIO = "radio", CARPLAY = "dipoaudio", BT = "audio.btaudio";
    /** 방송 이름 가운데 부분, 화면에 보일 이름. */
    private static final String[][] SOURCES = {
        {CARPLAY, "카플레이"}, {"gpmaudio", "안드로이드 오토"}, {BT, "블루투스"}, {RADIO, "라디오"},
        {"audio.usb", "USB"}, {"audio.mymusic", "내 음악"}, {"audio.ipod", "iPod"},
        {"melon_music", "멜론"}, {"genie_music", "지니"}, {"nature_sound", "자연의 소리"},
    };
    private static final String[] TIME = {"com.hkmc.audio.timeupdate"};
    /** update_key: 이번 방송에서 바뀐 항목. 표시가 없는 항목은 옛 값이라 쓰지 않는다. */
    private static final int TITLE = 4, POSITION = 8, DURATION = 0x10, ARTIST = 0x200, PLAYING = 0x2000;

    /** 지금 소리가 나는 곳(CarData가 넣음). 모르면 -1. */
    volatile int mode = -1;
    /** 점검 화면용: 마지막으로 받은 방송. */
    String last = "아직 없음";
    /** 지금 블루투스 곡 이름. 표지를 찾는 작업 스레드가 본다. 블루투스가 아니면 null. */
    volatile String bluetoothTitle;
    int count;

    private final Context context;
    private int users, askedMode = -1;
    private String kind;
    private NowPlaying now;
    private long sampledAt;

    CarSongs(Context context) { this.context = context; }

    void start() {
        if (users++ > 0) { ask(); return; }
        IntentFilter f = new IntentFilter();
        for (String[] s : SOURCES) f.addAction("com.hkmc." + s[0] + TAIL);
        for (String t : TIME) f.addAction(t);
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(this, f, Context.RECEIVER_EXPORTED);
        else context.registerReceiver(this, f);
        ask();
    }

    void stop() {
        if (--users == 0) context.unregisterReceiver(this);
    }

    /** 순정 재생기에 지금 곡을 다시 알려 달라고 한다. 순정 홈이 켜질 때 하는 것과 같다. */
    void ask() { context.sendBroadcast(new Intent("com.hkmc.request.widgetupdate")); }

    boolean isRadio() { return mode == RADIO_FM || mode == RADIO_FM2 || mode == RADIO_AM || (mode < 0 && RADIO.equals(kind)); }
    boolean isBluetooth() { return mode == BLUETOOTH || (mode < 0 && BT.equals(kind)); }
    boolean isCarPlay() { return CARPLAY.equals(kind) && fits(kind); }

    /** 지금 곡. 받은 적 없거나 다른 곳에서 소리가 나면 null. */
    NowPlaying read() {
        if (mode != askedMode) { // 소리 나는 곳이 바뀌면 새로 물어본다
            askedMode = mode;
            ask();
        }
        if (now == null || !fits(kind)) return null;
        NowPlaying n = new NowPlaying();
        n.source = now.source;
        n.title = now.title;
        n.artist = now.artist;
        n.playing = now.playing;
        n.live = now.live;
        n.durationMs = now.durationMs;
        n.positionMs = now.positionMs + (now.playing ? Math.min(3500, SystemClock.elapsedRealtime() - sampledAt) : 0);
        if (n.durationMs > 0) n.positionMs = Math.min(n.positionMs, n.durationMs);
        return n;
    }

    /** 쉬고 있는 재생기도 가끔 방송을 보내므로 지금 소리 나는 곳의 것만 쓴다. */
    private boolean fits(String k) {
        if (mode < 0) return true;
        if (isRadio()) return RADIO.equals(k);
        if (mode == BLUETOOTH) return BT.equals(k);
        return !RADIO.equals(k) && !BT.equals(k);
    }

    @Override public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        try {
            Bundle x = intent.getExtras();
            if (x == null) return;
            if (action.endsWith(TAIL)) update(action.substring("com.hkmc.".length(), action.length() - TAIL.length()), x);
            else if (now != null && !now.live) time(x, -1);
        } catch (RuntimeException e) { // 이 앱에 없는 형식이 섞인 방송
            last = "읽지 못함";
        }
        bluetoothTitle = now != null && BT.equals(kind) ? now.title : null;
    }

    private void update(String k, Bundle x) {
        String name = null;
        for (String[] s : SOURCES) if (s[0].equals(k)) name = s[1];
        if (name == null) return;
        count++;
        last = name;
        if (!fits(k)) return;
        if (now == null || !k.equals(kind)) {
            now = new NowPlaying();
            now.source = name;
            kind = k;
        }
        if (RADIO.equals(k)) {
            radio(x);
            return;
        }
        int changed = x.containsKey("update_key") ? (int) number(x, "update_key", -1) : -1;
        if (changed < 0 || changed == Integer.MAX_VALUE) changed = -1; // 전부
        String title = has(x, changed, TITLE, "filename") ? text(x, "filename") : now.title;
        if (title != null && !title.equals(now.title)) {
            now.positionMs = 0;
            sampledAt = SystemClock.elapsedRealtime();
        }
        if (title != null) now.title = title; // 곡이 바뀌는 순간 빈 제목이 잠깐 온다
        if (has(x, changed, ARTIST, "artist_name")) now.artist = text(x, "artist_name");
        time(x, changed);
        if (has(x, changed, PLAYING, "playstate")) {
            now.positionMs = read() == null ? now.positionMs : read().positionMs;
            now.playing = number(x, "playstate", 1) == 1;
            sampledAt = SystemClock.elapsedRealtime();
        }
    }

    private void time(Bundle x, int changed) {
        if (has(x, changed, DURATION, "audio_total_time")) now.durationMs = Math.max(0, number(x, "audio_total_time", 0));
        if (has(x, changed, POSITION, "audio_current_time")) {
            now.positionMs = Math.max(0, number(x, "audio_current_time", 0));
            sampledAt = SystemClock.elapsedRealtime();
        }
    }

    private void radio(Bundle x) {
        String band = text(x, "radio_mode");
        // 919는 FM 91.9일 수도 AM 919일 수도 있어 숫자로 짐작하지 않는다
        boolean am = mode == RADIO_AM || (band != null && band.toUpperCase(Locale.US).contains("AM"));
        String frequency = text(x, "frq_total");
        if (frequency != null) try {
            double f = Double.parseDouble(frequency);
            if (f <= 0) frequency = null;
            else if (am) frequency = "AM " + Math.round(f);
            else frequency = String.format(Locale.US, "FM %.1f", f >= 2000 ? f / 100 : f > 200 ? f / 10 : f);
        } catch (NumberFormatException e) {
            // 이미 글자로 된 주파수
        }
        String station = text(x, "broad_name");
        now.title = station != null ? station : frequency;
        now.artist = station != null ? frequency : null;
        now.live = true;
        Object off = x.get("radio_sound_off");
        now.playing = !Boolean.TRUE.equals(off);
    }

    private static boolean has(Bundle x, int changed, int bit, String key) { return x.containsKey(key) && (changed & bit) != 0; }

    private static long number(Bundle x, String key, long other) {
        Object v = x.get(key);
        if (v instanceof Number) return ((Number) v).longValue();
        try {
            return v == null ? other : Long.parseLong(v.toString().trim());
        } catch (NumberFormatException e) {
            return other;
        }
    }

    private static String text(Bundle x, String key) {
        Object v = x.get(key);
        String s = v == null ? "" : v.toString().trim();
        return s.length() == 0 || s.equalsIgnoreCase("null") || s.equalsIgnoreCase("unknown") || s.equalsIgnoreCase("<unknown>") ? null : s;
    }
}
