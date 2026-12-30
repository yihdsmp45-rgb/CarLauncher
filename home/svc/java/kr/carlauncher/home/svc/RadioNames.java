package kr.carlauncher.home.svc;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * 점검 기록용: 저장한 방송을 앞뒤로 넘기는 이름을 찾는다. 읽기만 하고 부르지 않는다.
 * 지금 쓰는 225·226(SEEK)은 주파수를 훑는다. 핸들 버튼을 짧게 누른 것이나 순정 홈의 라디오 버튼이 저장한 방송을 넘긴다.
 */
final class RadioNames {
    private static final Pattern FILE = Pattern.compile("(?i).*(radio|launcher_wp3|mediagate).*\\.(odex|dex)");
    private static final Pattern NAME = Pattern.compile("(?i).*(seek|preset|prev|next|swrc|steer|skip|widget).*");

    static String find() {
        StringBuilder s = new StringBuilder();
        try {
            for (Field f : android.view.KeyEvent.class.getFields())
                if (f.getName().startsWith("KEYCODE_") && f.getInt(null) > 215) s.append(f.getName()).append(" = ").append(f.getInt(null)).append('\n');
        } catch (Throwable t) {
            s.append(t).append('\n');
        }
        for (String c : new String[] {"com.hkmc.media.IRadioService", "com.hkmc.server.IHkmcInputPolicyService", "com.hkmc.mode.IModeManager"}) {
            try {
                for (Method m : Class.forName(c).getDeclaredMethods()) s.append(m.toGenericString()).append('\n');
            } catch (Throwable t) {
                s.append(c).append(" 없음\n");
            }
        }
        for (String dir : new String[] {"/system/app", "/system/priv-app", "/data/dalvik-cache"}) {
            File[] files = new File(dir).listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!FILE.matcher(f.getName()).matches()) continue;
                s.append("파일 ").append(f).append(' ').append(f.length()).append('\n');
                int n = 0;
                for (String w : words(f)) if (n++ < 400) s.append("  ").append(w).append('\n');
            }
        }
        return s.toString();
    }

    /** 파일 안의 글 가운데 명령 이름처럼 생긴 것(점이나 밑줄이 있고 빈칸·/ 없음). */
    private static TreeSet<String> words(File f) {
        TreeSet<String> out = new TreeSet<String>();
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), 65536)) {
            byte[] b = new byte[65536];
            StringBuilder w = new StringBuilder();
            for (int n; (n = in.read(b)) > 0; ) {
                for (int i = 0; i < n; i++) {
                    char c = (char) (b[i] & 255);
                    if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '_') { if (w.length() < 200) w.append(c); continue; }
                    if (w.length() >= 8 && w.length() < 200 && (w.indexOf(".") > 0 || w.indexOf("_") > 0) && NAME.matcher(w).matches()) out.add(w.toString());
                    w.setLength(0);
                }
            }
        } catch (IOException e) {
            out.add(e.toString());
        }
        return out;
    }

    private RadioNames() { }
}
