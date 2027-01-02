package kr.carlauncher.home.ipc;

/** 오토워머와 Driver Only 자동 설정. 앱에서 고르고 서비스가 그대로 따른다. 줄은 0 추움, 1 쌀쌀함, 2 더움. */
public final class WarmPlan {
    /** 10분 뒤: 그대로, 2단 유지, 1단으로, 끄기. */
    public static final int STAY = 0, KEEP = 1, LOW = 2, OFF = 3;

    public boolean on;
    /** 바깥 온도 기준. at[0] 아래, at[1] 아래, at[2] 위. 늘 at[0] < at[1] < at[2]. */
    public final int[] at = {0, 10, 26};
    /** 줄마다 운전석·조수석 단수(0은 켜지 않음). 조수석은 벨트를 맬 때 켠다. 더움 줄은 통풍, 나머지는 열선. */
    public final int[][] seat = {{3, 3}, {2, 2}, {2, 2}};
    /** 추움·쌀쌀함 줄의 핸들 열선. */
    public final boolean[] wheel = {true, true};
    public int after = LOW;
    /** 공조의 Driver Only를 조수석 벨트에 맞출지. 오토워머를 꺼도 따로 움직인다. */
    public boolean only;

    /** 이 온도에 맞는 줄. 켜지 않는 온도면 -1. */
    public int row(float c) { return c < at[0] ? 0 : c < at[1] ? 1 : c > at[2] ? 2 : -1; }

    /** 기준 온도를 한 칸 옮긴다. 옆 줄과 겹치면 그대로 둔다. */
    public void move(int row, int by) {
        int v = at[row] + by, min = row == 0 ? -20 : at[row - 1] + 1, max = row == 2 ? 40 : at[row + 1] - 1;
        if (v >= min && v <= max) at[row] = v;
    }

    public WarmPlan copy() { return parse(toString()); }

    @Override public String toString() {
        return (on ? 1 : 0) + "," + at[0] + "," + at[1] + "," + at[2] + "," + seat[0][0] + "," + seat[0][1] + "," + seat[1][0] + "," + seat[1][1]
                + "," + seat[2][0] + "," + seat[2][1] + "," + (wheel[0] ? 1 : 0) + "," + (wheel[1] ? 1 : 0) + "," + after + ",3," + (only ? 1 : 0); // 3은 형식 번호
    }

    /** 깨졌거나 범위를 벗어나면 null. */
    public static WarmPlan parse(String text) {
        String[] s = text == null ? new String[0] : text.trim().split(",", -1);
        if (s.length != 13 && !(s.length == 14 && s[13].equals("2")) && !(s.length == 15 && s[13].equals("3"))) return null; // 1.16, 1.17, 지금
        int[] v = new int[13];
        try { for (int i = 0; i < 13; i++) v[i] = Integer.parseInt(s[i]); } catch (NumberFormatException e) { return null; }
        if (v[1] < -20 || v[1] >= v[2] || v[2] >= v[3] || v[3] > 40 || v[12] < 0 || v[12] > 3) return null;
        for (int i = 4; i < 10; i++) if (v[i] < 0 || v[i] > 3) return null;
        WarmPlan p = new WarmPlan();
        p.on = v[0] == 1;
        System.arraycopy(v, 1, p.at, 0, 3);
        for (int i = 0; i < 6; i++) p.seat[i / 2][i % 2] = v[4 + i];
        // 1.16에서는 벨트를 몰라 조수석이 처음부터 '켜지 않음'이었다. 고른 적이 없으면 운전석과 같게 시작한다
        if (s.length == 13 && v[5] + v[7] + v[9] == 0) for (int[] r : p.seat) r[1] = r[0];
        p.wheel[0] = v[10] == 1;
        p.wheel[1] = v[11] == 1;
        p.after = v[12];
        p.only = s.length == 15 && s[14].equals("1");
        return p;
    }
}
