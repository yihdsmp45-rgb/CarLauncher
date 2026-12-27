package kr.carlauncher;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/** 긴 글을 압축해 QR 여러 개에 나눠 담는다. 읽는 쪽은 tools/read-check.mjs. */
final class Pieces {
    private static final String BASE45 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
    /** 머리 10자(CL + 묶음 표시 4 + 번호 2 + 전체 2)를 뺀 자리에 들어가는 바이트 수. 두 바이트가 세 글자다. */
    private static final int BYTES = (Qr.MOST - 10) / 3 * 2;

    static List<String> of(String text) {
        byte[] raw = text.getBytes(Charset.forName("UTF-8"));
        CRC32 crc = new CRC32();
        crc.update(raw);
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        deflater.setInput(raw);
        deflater.finish();
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        byte[] block = new byte[4096];
        while (!deflater.finished()) packed.write(block, 0, deflater.deflate(block));
        deflater.end();
        byte[] all = packed.toByteArray();
        int total = (all.length + BYTES - 1) / BYTES;
        if (total > 99) throw new IllegalArgumentException("너무 김");
        List<String> pieces = new ArrayList<>();
        for (int p = 0; p < total; p++) {
            StringBuilder s = new StringBuilder(String.format(Locale.US, "CL%04X%02d%02d", crc.getValue() & 0xFFFF, p + 1, total));
            for (int i = p * BYTES, end = Math.min(all.length, i + BYTES); i < end; i += 2) {
                boolean pair = i + 1 < end;
                int v = pair ? (all[i] & 255) << 8 | all[i + 1] & 255 : all[i] & 255;
                s.append(BASE45.charAt(v % 45)).append(BASE45.charAt(v / 45 % 45));
                if (pair) s.append(BASE45.charAt(v / 2025));
            }
            pieces.add(s.toString());
        }
        return pieces;
    }

    private Pieces() { }
}
