package kr.carlauncher.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

/** USB의 CarLauncher 폴더에 있는 car.png(또는 jpg)를 앱 안으로 옮겨 둔다. USB를 빼도 남는다. */
final class Photo {
    private static final String[] NAMES = {"car.png", "car.jpg", "car.jpeg"};
    private static final int LONGEST = 1000;

    static File saved(Context c) { return new File(c.getFilesDir(), "car.img"); }
    static File waiting(Context c) { return new File(c.getFilesDir(), "car.new"); }

    /** USB에서 찾아 '저장 전' 자리에 둔다. 없거나 읽지 못하면 null. */
    static Bitmap fromUsb(Context c) {
        for (String root : roots()) {
            for (File dir : new File[] {new File(root, "CarLauncher"), new File(root)}) {
                File[] files = dir.listFiles();
                if (files == null) continue;
                for (String name : NAMES) for (File f : files) {
                    if (!f.getName().equalsIgnoreCase(name)) continue;
                    Bitmap b = read(f);
                    if (b != null && write(b, waiting(c))) return b;
                }
            }
        }
        return null;
    }

    static Bitmap read(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int longest = Math.max(o.outWidth, o.outHeight);
            if (longest <= 0) return null;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (longest / (o.inSampleSize * 2) >= LONGEST) o.inSampleSize *= 2;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) return null;
            if (cut(b)) b = trim(b);
            float k = LONGEST / (float) Math.max(b.getWidth(), b.getHeight());
            return k >= 1 ? b : Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** 둘레의 투명한 여백을 잘라 차가 크게 나오게 한다. */
    private static Bitmap trim(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), left = w, top = h, right = -1, bottom = -1;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if ((row[x] >>> 24) >= 20) {
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = y;
            }
        }
        return right < 0 ? b : Bitmap.createBitmap(b, left, top, right - left + 1, bottom - top + 1);
    }

    /** 배경이 투명한 차 사진인지. 네 귀퉁이 가운데 셋 이상이 비어 있으면 그렇게 본다. */
    static boolean cut(Bitmap b) {
        if (!b.hasAlpha()) return false;
        int w = b.getWidth() - 1, h = b.getHeight() - 1, clear = 0;
        for (int[] p : new int[][] {{0, 0}, {w, 0}, {0, h}, {w, h}}) if ((b.getPixel(p[0], p[1]) >>> 24) < 20) clear++;
        return clear >= 3;
    }

    private static boolean write(Bitmap b, File to) {
        try (FileOutputStream out = new FileOutputStream(to)) {
            return b.compress(cut(b) ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 90, out);
        } catch (IOException e) {
            return false;
        }
    }

    private static Set<String> roots() {
        Set<String> found = new LinkedHashSet<>();
        for (int i = 0; i < 3; i++) found.add("/storage/usb" + i);
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/mounts"))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] p = line.split(" ");
                if (p.length > 2 && p[1].toLowerCase(java.util.Locale.US).contains("usb")) found.add(p[1].replace("\\040", " "));
            }
        } catch (IOException e) {
            // 알려진 자리만 본다
        }
        return found;
    }

    private Photo() { }
}
