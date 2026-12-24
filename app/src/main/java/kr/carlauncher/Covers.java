package kr.carlauncher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import java.io.File;

/**
 * 블루투스 곡의 앨범 표지. 순정 블루투스가 휴대폰에서 받아 잠깐(약 5초) 파일로 두었다 지우므로 그동안 읽어 둔다.
 * 작업 스레드에서만 부르고, 화면은 bitmap만 본다. 폴더 이름과 이런 동작은 K8의 공개 기록에서 알았고 코드는 새로 썼다.
 */
final class Covers {
    private static final File[] FOLDERS = {new File("/mnt/bt_cover_art/0"), new File("/mnt/bt_cover_art/1")};
    private static final long FRESH_MS = 15000, MAX_BYTES = 8 << 20;
    private static final int SIZE = 320;

    volatile Bitmap bitmap;
    /** 점검 화면용. */
    volatile String state = "아직 없음";
    private final CoverRule rule = new CoverRule();
    private String seen = "", used = "";
    private int count;

    /** 지금 블루투스 곡 이름. 블루투스가 아니면 null. */
    void poll(String title) {
        if (title == null) return;
        if (rule.dropFor(title, SystemClock.elapsedRealtime())) bitmap = null;
        File newest = null;
        boolean blocked = false;
        for (File folder : FOLDERS) {
            File[] files = folder.listFiles();
            if (files == null) {
                blocked |= folder.exists();
                continue;
            }
            for (File f : files) {
                // 받는 중인 파일은 읽을 수 없다. 오래된 것은 지난 곡의 것이다
                if (!f.isFile() || !f.canRead() || Math.abs(System.currentTimeMillis() - f.lastModified()) > FRESH_MS) continue;
                if (newest == null || f.lastModified() > newest.lastModified()) newest = f;
            }
        }
        if (newest == null) {
            if (count == 0) state = blocked ? "폴더 막힘" : "아직 없음";
            return;
        }
        String key = newest.getPath() + ":" + newest.length() + ":" + newest.lastModified();
        boolean settled = key.equals(seen); // 두 번 이어서 그대로면 다 받은 것
        seen = key;
        if (!settled || key.equals(used)) return;
        used = key;
        Bitmap b = decode(newest);
        if (b == null) {
            state = "그림을 열 수 없음";
            return;
        }
        rule.loaded(newest.getPath() + ":" + newest.length(), SystemClock.elapsedRealtime());
        bitmap = b;
        state = "받음 · " + ++count + "번";
    }

    private static Bitmap decode(File file) {
        if (file.length() <= 0 || file.length() > MAX_BYTES) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= SIZE) o.inSampleSize *= 2;
        try {
            return BitmapFactory.decodeFile(file.getPath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
