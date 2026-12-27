package kr.carlauncher;

/** QR 코드 그림. 크기와 방식을 하나로 고정한다: 15형(77칸), 오류 정정 M(약 15%), 숫자·대문자 전용, 마스크 0. ISO/IEC 18004. */
final class Qr {
    static final int SIZE = 77, MOST = 600;
    private static final String CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
    private static final int VERSION = 15, BLOCKS = 10, SHORT_BLOCKS = 5, SHORT = 41, CHECK = 24, DATA = 5 * 41 + 5 * 42;
    private static final int[] MARKS = {6, 26, 48, 70};

    private final boolean[][] dark = new boolean[SIZE][SIZE], fixed = new boolean[SIZE][SIZE];

    /** @return [줄][칸], 검은 칸이 true */
    static boolean[][] of(String text) {
        if (text.length() > MOST) throw new IllegalArgumentException("너무 김");
        Qr q = new Qr();
        q.frame();
        q.fill(blocks(data(text)));
        return q.dark;
    }

    private static byte[] data(String text) {
        byte[] out = new byte[DATA];
        int at = put(out, 0, 2, 4);
        at = put(out, at, text.length(), 11);
        for (int i = 0; i < text.length(); i += 2) {
            int a = code(text.charAt(i));
            at = i + 1 < text.length() ? put(out, at, a * 45 + code(text.charAt(i + 1)), 11) : put(out, at, a, 6);
        }
        at = Math.min(at + 4, DATA * 8);
        for (int i = (at + 7) / 8, pad = 0xEC; i < DATA; i++, pad ^= 0xEC ^ 0x11) out[i] = (byte) pad;
        return out;
    }

    private static int code(char c) {
        int i = CHARS.indexOf(c);
        if (i < 0) throw new IllegalArgumentException("못 쓰는 글자 " + c);
        return i;
    }

    private static int put(byte[] out, int at, int value, int bits) {
        for (int i = bits - 1; i >= 0; i--, at++) if ((value >> i & 1) != 0) out[at / 8] |= 0x80 >> at % 8;
        return at;
    }

    /** 조각마다 정정 값을 붙이고 번갈아 섞는다. */
    private static byte[] blocks(byte[] data) {
        byte[] divisor = divisor(), out = new byte[DATA + BLOCKS * CHECK];
        byte[][] part = new byte[BLOCKS][], check = new byte[BLOCKS][];
        for (int b = 0, from = 0; b < BLOCKS; b++) {
            int length = b < SHORT_BLOCKS ? SHORT : SHORT + 1;
            part[b] = java.util.Arrays.copyOfRange(data, from, from += length);
            check[b] = remainder(part[b], divisor);
        }
        int n = 0;
        for (int i = 0; i <= SHORT; i++) for (byte[] p : part) if (i < p.length) out[n++] = p[i];
        for (int i = 0; i < CHECK; i++) for (byte[] c : check) out[n++] = c[i];
        return out;
    }

    private static byte[] divisor() {
        byte[] d = new byte[CHECK];
        d[CHECK - 1] = 1;
        int root = 1;
        for (int i = 0; i < CHECK; i++) {
            for (int j = 0; j < CHECK; j++) {
                d[j] = (byte) times(d[j] & 255, root);
                if (j + 1 < CHECK) d[j] ^= d[j + 1];
            }
            root = times(root, 2);
        }
        return d;
    }

    private static byte[] remainder(byte[] data, byte[] divisor) {
        byte[] r = new byte[CHECK];
        for (byte b : data) {
            int f = (b ^ r[0]) & 255;
            System.arraycopy(r, 1, r, 0, CHECK - 1);
            r[CHECK - 1] = 0;
            for (int i = 0; i < CHECK; i++) r[i] ^= (byte) times(divisor[i] & 255, f);
        }
        return r;
    }

    private static int times(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) z = z << 1 ^ (z >> 7) * 0x11D ^ (y >> i & 1) * x;
        return z;
    }

    private void set(int x, int y, boolean on) {
        dark[y][x] = on;
        fixed[y][x] = true;
    }

    private void frame() {
        for (int i = 0; i < SIZE; i++) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0); }
        corner(3, 3);
        corner(SIZE - 4, 3);
        corner(3, SIZE - 4);
        for (int x : MARKS) for (int y : MARKS) {
            if ((x == 6 && (y == 6 || y == 70)) || (x == 70 && y == 6)) continue;
            for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) set(x + dx, y + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
        }
        int format = 0x5412; // 정정 M(00), 마스크 0
        for (int i = 0; i < 15; i++) {
            boolean on = (format >> i & 1) != 0;
            if (i < 6) set(8, i, on); else if (i < 8) set(8, i + 1, on); else if (i == 8) set(7, 8, on); else set(14 - i, 8, on);
            if (i < 8) set(SIZE - 1 - i, 8, on); else set(8, SIZE - 15 + i, on);
        }
        set(8, SIZE - 8, true);
        int rest = VERSION;
        for (int i = 0; i < 12; i++) rest = rest << 1 ^ (rest >> 11) * 0x1F25;
        int bits = VERSION << 12 | rest;
        for (int i = 0; i < 18; i++) {
            boolean on = (bits >> i & 1) != 0;
            set(SIZE - 11 + i % 3, i / 3, on);
            set(i / 3, SIZE - 11 + i % 3, on);
        }
    }

    private void corner(int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++) for (int dx = -4; dx <= 4; dx++) {
            int x = cx + dx, y = cy + dy, d = Math.max(Math.abs(dx), Math.abs(dy));
            if (x >= 0 && x < SIZE && y >= 0 && y < SIZE) set(x, y, d != 2 && d != 4);
        }
    }

    /** 오른쪽 아래부터 두 칸씩 위아래로 오가며 채운다. */
    private void fill(byte[] all) {
        int i = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int v = 0; v < SIZE; v++) for (int j = 0; j < 2; j++) {
                int x = right - j, y = (right + 1 & 2) == 0 ? SIZE - 1 - v : v;
                if (fixed[y][x]) continue;
                boolean on = i < all.length * 8 && (all[i / 8] >> 7 - i % 8 & 1) != 0;
                i++;
                dark[y][x] = on ^ (x + y) % 2 == 0;
            }
        }
    }

    private Qr() { }
}
