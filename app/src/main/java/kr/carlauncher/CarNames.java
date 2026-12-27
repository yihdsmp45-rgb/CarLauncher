package kr.carlauncher;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 순정 프로그램 파일 안에서 기어 단수·오토홀드와 관련된 이름을 찾는다. 파일의 글자만 훑고 실행하지 않는다.
 * 이름이 하나도 없으면 이 차 내비로는 읽을 수 없다고 볼 근거가 된다.
 */
final class CarNames {
    private static final File FOLDER = new File("/system/framework");
    static final Pattern HOLD = Pattern.compile("(?i:(auto|brake|vehicle|veh)_?hold)|AVH|Avh");
    private static final Pattern OTHER = Pattern.compile("(?i:gear)|TCU|Tcu|EPB|Epb|(?i:shift_?(lever|pos|ind))");
    private static final int MAX = 400;

    /** 찾은 이름. 아직이면 null. 오래 걸려 한 번만 찾는다. */
    static volatile List<String> found;
    private static boolean scanning;

    static synchronized void start() {
        if (found != null || scanning) return;
        scanning = true;
        new Thread(() -> {
            List<String> names;
            try {
                names = scan();
            } catch (RuntimeException e) {
                names = Collections.singletonList("찾는 중 오류 " + e.getClass().getSimpleName());
            }
            found = names;
        }).start();
    }

    /** 순정 라이브러리 파일들. 다른 기기에서는 비어 있다. */
    static List<File> jars() {
        List<File> found = new ArrayList<>();
        File[] all = FOLDER.listFiles();
        if (all == null) return found;
        Arrays.sort(all);
        for (File f : all) if (f.getName().endsWith(".jar") && ours(f)) found.add(f);
        return found;
    }

    private static boolean ours(File f) {
        String n = f.getName().toLowerCase(Locale.US);
        for (String word : new String[] {"automotive", "hkmc", "mobis", "hcan", "telematics", "daudio"}) if (n.contains(word)) return true;
        return false;
    }

    /** 오토홀드로 보이는 이름을 먼저, 나머지는 가나다순. 읽지 못한 파일이 있으면 맨 앞에 적는다. */
    static List<String> scan() {
        TreeSet<String> hold = new TreeSet<>(), other = new TreeSet<>();
        int files = 0, failed = 0;
        File[] all = FOLDER.listFiles();
        if (all != null) for (File f : all) {
            if (!ours(f)) continue;
            try {
                if (f.getName().endsWith(".odex")) {
                    try (InputStream in = new FileInputStream(f)) { words(in, hold, other); }
                } else if (f.getName().endsWith(".jar")) {
                    try (ZipFile zip = new ZipFile(f)) {
                        for (ZipEntry e : Collections.list(zip.entries()))
                            if (e.getName().endsWith(".dex")) try (InputStream in = zip.getInputStream(e)) { words(in, hold, other); }
                    }
                } else continue;
                files++;
            } catch (IOException e) {
                failed++;
            }
        }
        List<String> result = new ArrayList<>();
        result.add(files == 0 ? "순정 파일을 찾지 못함" : "파일 " + files + "개" + (failed == 0 ? "" : ", 못 읽음 " + failed + "개") + " · 오토홀드 " + hold.size() + "개 · 기어 등 " + other.size() + "개");
        result.addAll(hold);
        result.addAll(other);
        return result.size() > MAX ? new ArrayList<>(result.subList(0, MAX)) : result;
    }

    private static void words(InputStream raw, TreeSet<String> hold, TreeSet<String> other) throws IOException {
        InputStream in = new BufferedInputStream(raw, 1 << 16);
        byte[] block = new byte[1 << 16];
        StringBuilder word = new StringBuilder();
        for (int n; (n = in.read(block)) > 0; ) for (int i = 0; i < n; i++) {
            char c = (char) (block[i] & 0xff);
            if (c < 128 && (Character.isLetterOrDigit(c) || c == '_')) {
                if (word.length() < 100) word.append(c);
                continue;
            }
            if (word.length() >= 3) keep(word.toString(), hold, other);
            word.setLength(0);
        }
        if (word.length() >= 3) keep(word.toString(), hold, other);
    }

    private static void keep(String w, TreeSet<String> hold, TreeSet<String> other) {
        if (HOLD.matcher(w).find()) hold.add(w);
        else if (OTHER.matcher(w).find()) other.add(w);
    }

    private CarNames() { }
}
