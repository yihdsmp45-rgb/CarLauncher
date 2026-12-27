package kr.carlauncher;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 꽂혀 있는 USB에 점검 결과를 파일로 남긴다. 차가 앱의 쓰기를 막을 수 있어 다시 읽어 확인한 것만 저장된 것으로 본다. */
final class Usb {
    /** 저장된 파일. 못 했으면 null이고 why에 이유가 있다. */
    File saved;
    String why = "USB를 찾지 못함";

    static Usb save(Context context, String name, String text) {
        Usb u = new Usb();
        Set<File> folders = new LinkedHashSet<>();
        for (String root : roots(mounts())) {
            File r = new File(root);
            if (!isUsb(root, new File(r, "NEMESIS.data").exists()) || same(r, Environment.getExternalStorageDirectory())) continue;
            folders.add(new File(r, "CarLauncher"));
            folders.add(new File(r, "Android/data/" + context.getPackageName() + "/files")); // 4.4가 앱에 허락하는 자리
        }
        if (!folders.isEmpty() && Build.VERSION.SDK_INT >= 19) context.getExternalFilesDirs(null); // 위 둘째 폴더를 시스템이 만들게 한다
        for (File folder : folders) {
            try {
                u.saved = write(folder, name, text.getBytes("UTF-8"));
                return u;
            } catch (IOException | RuntimeException e) {
                u.why = "USB에 쓰지 못함 (" + e.getMessage() + ")";
            }
        }
        return u;
    }

    private static File write(File folder, String name, byte[] bytes) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("폴더 만들기 막힘");
        File f = new File(folder, name);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(bytes);
            out.getFD().sync();
        }
        byte[] back = new byte[bytes.length];
        try (FileInputStream in = new FileInputStream(f)) {
            int at = 0;
            for (int n; at < back.length && (n = in.read(back, at, back.length - at)) > 0; ) at += n;
        }
        if (f.length() != bytes.length || !Arrays.equals(bytes, back)) throw new IOException("다시 읽은 내용이 다름");
        try {
            Runtime.getRuntime().exec("sync").waitFor(); // 바로 뽑아도 남게 폴더 정보까지 쓴다
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return f;
    }

    static List<String> mounts() {
        List<String> lines = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/mounts"))) {
            for (String s; (s = in.readLine()) != null; ) lines.add(s);
        } catch (IOException e) {
            // 못 읽으면 USB를 찾지 못한 것으로 둔다
        }
        return lines;
    }

    /** 저장 장치로 보이는 연결 자리. 형식: 장치 자리 종류 … */
    static List<String> roots(List<String> mounts) {
        List<String> found = new ArrayList<>();
        for (String line : mounts) {
            String[] p = line.split(" ");
            if (p.length < 3) continue;
            String type = p[2].toLowerCase(Locale.US), path = p[1].replace("\\040", " ");
            if (type.contains("fat") || type.contains("ntfs") || type.startsWith("fuse") || type.equals("ufsd") || type.equals("sdcardfs"))
                if (!found.contains(path)) found.add(path);
        }
        return found;
    }

    /** 내비 안의 저장 공간을 USB로 잘못 알리지 않게, 이름에 usb가 있거나 우리가 만든 설치 USB일 때만. */
    static boolean isUsb(String path, boolean hasPackage) { return hasPackage || path.toLowerCase(Locale.US).contains("usb"); }

    private static boolean same(File a, File b) {
        try {
            return a.getCanonicalPath().equals(b.getCanonicalPath());
        } catch (IOException e) {
            return false;
        }
    }

    private Usb() { }
}
