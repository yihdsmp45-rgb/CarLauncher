package kr.carlauncher.home;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 점검 기록에 함께 들어갈 앱 쪽 기록(지도, 라디오). 서비스가 읽어 USB에 저장한다. 30KB가 넘으면 새로 쓴다. */
final class Notes {
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();

    static void add(Context c, String text) {
        Log.i("CarHomeNote", text);
        File f = new File(c.getFilesDir(), "notes.log");
        String line = new SimpleDateFormat("MM-dd HH:mm:ss ", Locale.US).format(new Date()) + text + "\n";
        WRITER.execute(() -> {
            try (FileOutputStream out = new FileOutputStream(f, f.length() < 30000)) {
                out.write(line.getBytes("UTF-8"));
            } catch (IOException e) {
                // 기록이 없어도 기능은 된다
            }
        });
    }

    private Notes() { }
}
