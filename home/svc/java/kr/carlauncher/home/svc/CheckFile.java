package kr.carlauncher.home.svc;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 꽂혀 있는 USB의 CarLauncher 폴더에 점검 글을 남긴다. */
final class CheckFile {
    /** 저장했으면 빈 글, 못 했으면 화면에 보일 이유. */
    static String save(String text) {
        String why = "USB를 꽂고 다시 길게 눌러 주세요";
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/mounts"))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] p = line.split(" ");
                if (p.length < 4 || !p[1].matches("/(storage|mnt|mnt/media_rw)/usb[^/]*") || p[2].equals("tmpfs")) continue;
                File dir = new File(p[1], "CarLauncher");
                File f = new File(dir, "carhome-check-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".txt");
                byte[] b = text.getBytes("UTF-8");
                try {
                    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdir");
                    try (FileOutputStream out = new FileOutputStream(f)) {
                        out.write(b);
                        out.getFD().sync();
                    }
                    if (f.length() == b.length) return "";
                } catch (IOException e) {
                    // 다음 자리
                }
                why = "USB에 저장하지 못했습니다";
            }
        } catch (IOException e) {
            // 아래 이유를 그대로 쓴다
        }
        return why;
    }

    private CheckFile() { }
}
