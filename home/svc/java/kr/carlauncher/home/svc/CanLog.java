package kr.carlauncher.home.svc;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 점검 기록용: 차가 내비 안의 hscan_mux로 흘려보내는 신호를 잠깐 받아 번호별 마지막 값을 적는다. 듣기만 하고 보내지 않는다.
 * 쏘렌토 MQ4에서는 0x0B4의 5~8번째가 공기압(psi)이라고 알려졌다. 이 차에서도 맞는지, 아니면 몇 번인지 찾는다.
 */
final class CanLog {
    static String record(long ms) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        String end = listen(ms, all);
        return end + table(all.toByteArray());
    }

    /** 공기압 psi 넷과 저압 경고 넷(1이면 저압, 신호가 없으면 -1): 앞왼·앞오·뒤왼·뒤오. 아직 모르는 바퀴는 -1. 스포티지 NQ5는 0x0FC(12-30 실차), 신호는 1초에 열 번쯤 온다. */
    static int[] tires() {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        listen(600, all);
        return tires(all.toByteArray());
    }

    /** 4번째 값이 순정의 바퀴별 경고다. 두 비트씩이고 1·2가 경고, 3은 무효(K8 순정 해석을 적은 gen5w-ccnc-home-theme에서 알았다). */
    static int[] tires(byte[] d) {
        Map<Integer, int[]> seen = scan(d, new int[1]);
        keep(d, seen);
        int[] at = seen.get(0x0FC), out = {-1, -1, -1, -1, -1, -1, -1, -1};
        for (int i = 0; at != null && i < 4; i++) {
            int v = d[at[1] + 4 + i] & 255, warn = d[at[1] + 3] >> i * 2 & 3;
            if (v >= 5 && v <= 80) out[i] = v;
            out[4 + i] = warn == 1 || warn == 2 ? 1 : 0;
        }
        return out;
    }

    private static final int KEEP = 60;
    private static final java.util.ArrayDeque<String> kept = new java.util.ArrayDeque<String>();
    private static final Map<Integer, String> last = new TreeMap<Integer, String>();

    /** 점검 기록용: 공기압을 들을 때 함께 온 신호에서 바뀐 것만 시각과 함께 30분쯤 모은다. 엔진의 연료 사용량 신호를 찾는 데 쓴다. */
    private static void keep(byte[] d, Map<Integer, int[]> seen) {
        if (seen.isEmpty()) return;
        StringBuilder s = new StringBuilder(String.format(Locale.US, "%tT", System.currentTimeMillis()));
        synchronized (kept) {
            for (Map.Entry<Integer, int[]> e : seen.entrySet()) {
                String v = hex(d, e.getValue()[1], 8).replace(" ", "");
                if (!v.equals(last.put(e.getKey(), v))) s.append(String.format(Locale.US, " %X:%s", e.getKey(), v));
            }
            kept.add(s.toString());
            if (kept.size() > KEEP) kept.removeFirst();
        }
    }

    /** 흐름에 한 줄 보탠다. */
    static void add(String line) {
        synchronized (kept) { if (!kept.isEmpty()) kept.add(kept.removeLast() + " " + line); }
    }

    static String flow() {
        StringBuilder s = new StringBuilder();
        synchronized (kept) { for (String l : kept) s.append(l).append('\n'); }
        return s.toString();
    }

    /** 조수석 벨트. 신호가 없으면 null. 스포티지 NQ5는 0x001의 5번째 값에서 5~6번째 비트가 1이면 맨 것(12-31 실차). */
    static Boolean passengerBelt() {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        listen(300, all);
        byte[] d = all.toByteArray();
        int[] at = scan(d, new int[1]).get(0x001);
        return at == null ? null : (d[at[1] + 4] >> 4 & 3) == 1;
    }

    /** 점검 기록용: 순정 서비스가 모아 둔 신호(번호 2 + 값 8의 되풀이)에서 공기압 0x3A1. */
    static String service(byte[] d) {
        if (d == null) return "없음";
        for (int i = 0; i + 10 <= d.length; i += 10) if ((d[i] & 255) == 0x03 && (d[i + 1] & 255) == 0xA1) return hex(d, i + 2, 8);
        return "0x3A1 없음, 받은 바이트 " + d.length;
    }

    private static String listen(long ms, ByteArrayOutputStream all) {
        String end = "";
        LocalSocket s = new LocalSocket();
        try {
            s.connect(new LocalSocketAddress("hscan_mux", LocalSocketAddress.Namespace.ABSTRACT));
            s.setSoTimeout(1000);
            InputStream in = s.getInputStream();
            byte[] b = new byte[16384];
            for (long until = SystemClock.elapsedRealtime() + ms; SystemClock.elapsedRealtime() < until && all.size() < 4000000; ) {
                int n;
                try { n = in.read(b); } catch (IOException e) { continue; } // 1초 동안 온 것이 없음
                if (n < 0) { end = "끊김\n"; break; }
                all.write(b, 0, n);
            }
        } catch (IOException e) {
            end = e + "\n";
        } finally {
            try { s.close(); } catch (IOException ignored) { }
        }
        return end;
    }

    /** 묶음: FF ?? ?? ?? 8B C7 길이(2) 본문 검사값, 모두 XOR하면 0. 본문: C7 개수 00, 그다음 번호(2) 08 값(8)의 되풀이. */
    private static Map<Integer, int[]> scan(byte[] d, int[] frames) {
        Map<Integer, int[]> seen = new TreeMap<Integer, int[]>(); // 번호 → 온 횟수, 마지막 값의 자리
        for (int p = 0; p + 8 < d.length; ) {
            int len = (d[p + 6] & 255) << 8 | d[p + 7] & 255, all = len + 8, x = 0;
            if ((d[p] & 255) != 0xFF || len < 2 || len > 4096 || p + all > d.length) { p++; continue; }
            for (int i = 0; i < all; i++) x ^= d[p + i];
            if ((x & 255) != 0) { p++; continue; }
            frames[0]++;
            if ((d[p + 4] & 255) == 0x8B && (d[p + 5] & 255) == 0xC7 && (d[p + 8] & 255) == 0xC7) {
                for (int i = p + 11; i + 11 <= p + all - 1; i += 11) {
                    if (d[i + 2] != 8) break;
                    int id = (d[i] & 255) << 8 | d[i + 1] & 255;
                    int[] v = seen.get(id);
                    if (v == null) seen.put(id, v = new int[2]);
                    v[0]++;
                    v[1] = i + 3;
                }
            }
            p += all;
        }
        return seen;
    }

    static String table(byte[] d) {
        int[] good = new int[1];
        Map<Integer, int[]> seen = scan(d, good);
        StringBuilder s = new StringBuilder("받은 바이트 " + d.length + ", 맞는 묶음 " + good[0] + ", 번호 " + seen.size() + "개\n");
        for (Map.Entry<Integer, int[]> e : seen.entrySet()) {
            int at = e.getValue()[1];
            s.append(String.format(Locale.US, "0x%03X x%d %s", e.getKey(), e.getValue()[0], hex(d, at, 8)));
            // 25~45 사이이고 서로 8 넘게 차이 나지 않는 값 넷이 나란하면 공기압 후보
            for (int k = 0; k <= 4; k++) {
                int lo = 255, hi = 0;
                for (int j = 0; j < 4; j++) { int v = d[at + k + j] & 255; lo = Math.min(lo, v); hi = Math.max(hi, v); }
                if (lo >= 25 && hi <= 45 && hi - lo <= 8) s.append(String.format(Locale.US, "  후보 %d번째부터 %d/%d/%d/%d", k + 1, d[at + k], d[at + k + 1], d[at + k + 2], d[at + k + 3]));
            }
            s.append('\n');
        }
        if (seen.isEmpty() && d.length > 0) s.append("형식이 다름, 앞부분: ").append(hex(d, 0, Math.min(d.length, 600))).append('\n');
        return s.toString();
    }

    private static String hex(byte[] d, int at, int n) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n; i++) s.append(String.format(Locale.US, i == 0 ? "%02X" : " %02X", d[at + i] & 255));
        return s.toString();
    }

    private CanLog() { }
}
