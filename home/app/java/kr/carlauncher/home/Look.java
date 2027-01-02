package kr.carlauncher.home;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** SETUP의 '화면 꾸미기'에서 고르는 것과, 거기서 나오는 색. 고른 색 하나로 카드·테두리·아이콘 색을 모두 만든다. */
final class Look {
    static final int BLACK = 0, GRAY = 1, TINT = 2;      // 배경
    static final int NONE = 0, CAR = 1, PHOTO = 2;       // 차량 사진
    static final int[][] SWATCHES = {{172, 66}, {205, 90}, {225, 95}, {265, 88}, {320, 80}, {355, 95}, {22, 95}, {45, 92}, {130, 55}, {200, 6}};
    /** 유종. 0은 아직 안 고름. FUELS는 고르는 버튼의 글자, LABELS는 연료 칸의 글자. */
    static final int GASOLINE = 1, HYBRID = 4;
    static final String[] FUELS = {"", "휘발유", "디젤", "LPG", "하이브리드"}, LABELS = {"연료", "휘발유", "경유", "LPG", "연료"};
    static final int AMBER = 0xFFF0B45A;

    int hue = 172, vivid = 66, back = BLACK, car = CAR, size = 100, lift = 0, strength = 100, fuel = 0;
    /** 가운데에 순정 내비 지도를 보일지. 아니면 곡 정보. */
    boolean map = true;
    /** 안드로이드 오토·카플레이 위에 띠를 보일지. */
    boolean strip = true;
    final List<int[]> mine = new ArrayList<>();

    /** 고른 색, 밝은 것, 켜진 버튼, 켜진 버튼 어두운 쪽, 테두리, 카드 두 색, 바탕, 글자로 쓰는 고른 색, 바탕 아래쪽 빛, 막대의 빈 자리. */
    int accent, light, on, onDark, line, card1, card2, base, text, glow, track;

    Look() { colors(); }

    static Look load(SharedPreferences p) {
        Look l = new Look();
        l.hue = clamp(p.getInt("hue", l.hue), 0, 359);
        l.vivid = clamp(p.getInt("vivid", l.vivid), 0, 100);
        l.back = clamp(p.getInt("back", l.back), 0, 2);
        l.car = clamp(p.getInt("car", l.car), 0, 2);
        l.size = clamp(p.getInt("size", l.size), 60, 200);
        l.lift = clamp(p.getInt("lift", l.lift), -50, 50);
        l.strength = clamp(p.getInt("strength", l.strength), 10, 100);
        l.fuel = clamp(p.getInt("fuel", 0), 0, 4);
        l.map = p.getBoolean("map", true);
        l.strip = p.getBoolean("strip", true);
        l.mine.addAll(parse(p.getString("mine", "")));
        l.colors();
        return l;
    }

    boolean save(SharedPreferences p) {
        return p.edit().putInt("hue", hue).putInt("vivid", vivid).putInt("back", back).putInt("car", car).putInt("size", size)
                .putInt("lift", lift).putInt("strength", strength).putInt("fuel", fuel).putBoolean("map", map).putBoolean("strip", strip).putString("mine", format(mine)).commit();
    }

    Look copy() {
        Look l = new Look();
        l.hue = hue; l.vivid = vivid; l.back = back; l.car = car; l.size = size; l.lift = lift; l.strength = strength; l.fuel = fuel; l.map = map; l.strip = strip;
        for (int[] m : mine) l.mine.add(m.clone());
        l.colors();
        return l;
    }

    /** 처음 모습으로. 담아 둔 색과 유종, 띠는 남긴다. */
    Look first() {
        Look l = new Look();
        l.fuel = fuel;
        l.strip = strip;
        l.mine.addAll(mine);
        return l;
    }

    /** 지금 색을 담는다. 세 개가 넘으면 가장 오래된 것이 빠진다. */
    void keep() {
        for (int[] m : mine) if (m[0] == hue && m[1] == vivid) return;
        mine.add(new int[] {hue, vivid});
        while (mine.size() > 3) mine.remove(0);
    }

    void colors() {
        accent = accent(hue, vivid);
        base = back == BLACK ? 0xFF020506 : back == GRAY ? 0xFF15191C : hsl(hue, vivid * .5f, 7);
        int lift = back == BLACK ? 0xFF101619 : back == GRAY ? 0xFF20262A : hsl(hue, vivid * .45f, 12);
        light = mix(accent, 0xFFFFFFFF, .45f);
        text = mix(accent, 0xFFFFFFFF, .75f);
        on = mix(accent, base, .30f);
        onDark = mix(accent, base, .17f);
        line = mix(accent, base, .33f);
        card1 = mix(accent, lift, .06f);
        card2 = mix(accent, lift, .10f);
        glow = mix(accent, base, .14f);
        track = mix(0xFFFFFFFF, card2, .12f);
    }

    static int accent(int hue, int vivid) { return hsl(hue, vivid, vivid < 15 ? 88 : 62); }

    /** a를 part만큼, 나머지는 b. */
    static int mix(int a, int b, float part) {
        int out = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) out |= Math.round(((a >> s) & 255) * part + ((b >> s) & 255) * (1 - part)) << s;
        return out;
    }

    static int alpha(int color, float a) { return (color & 0xFFFFFF) | (Math.round(255 * a) << 24); }

    static int hsl(float h, float s, float l) {
        s /= 100; l /= 100;
        float a = s * Math.min(l, 1 - l);
        int out = 0xFF000000;
        int[] n = {0, 8, 4};
        for (int i = 0; i < 3; i++) {
            float k = (n[i] + h / 30) % 12;
            out |= Math.round(255 * (l - a * Math.max(-1, Math.min(Math.min(k - 3, 9 - k), 1)))) << (16 - 8 * i);
        }
        return out;
    }

    static String format(List<int[]> colors) {
        StringBuilder s = new StringBuilder();
        for (int[] c : colors) s.append(s.length() == 0 ? "" : " ").append(c[0]).append(',').append(c[1]);
        return s.toString();
    }

    static List<int[]> parse(String text) {
        List<int[]> out = new ArrayList<>();
        for (String s : text.split(" ")) {
            String[] p = s.split(",");
            try {
                if (p.length == 2 && out.size() < 3) out.add(new int[] {clamp(Integer.parseInt(p[0]), 0, 359), clamp(Integer.parseInt(p[1]), 0, 100)});
            } catch (NumberFormatException e) {
                // 깨진 것은 버린다
            }
        }
        return out;
    }

    static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
}
