package kr.carlauncher;

/** 화면 없이 도는 계산 시험. 실행: ./test/unit/run.sh */
public class LogicTest {
    static int failed, count;
    static void eq(String what, Object expected, Object got) {
        count++;
        if (!expected.equals(got)) { failed++; System.out.println("실패 " + what + ": " + expected + " 기대, " + got); }
    }
    static class Moved { static final int TRANSACTION_onDatcStatus = 9, TRANSACTION_onTemperatureInformation = 4; }
    static char gear(Integer micom, Integer raw, Boolean p, Boolean n, int kmh) { char c = Gear.of(micom, raw, p, n, kmh); return c == 0 ? '-' : c; }

    /** 20→60→20으로 천천히 달리며 견준다. */
    static SpeedMatch drive(float[] scale, float offset) {
        SpeedMatch m = new SpeedMatch(scale.length);
        for (int i = 0; i < 80; i++) {
            float g = 20 + (i < 40 ? i : 80 - i);
            Float[] raw = new Float[scale.length];
            for (int s = 0; s < raw.length; s++) raw[s] = Float.isNaN(scale[s]) ? null : g * scale[s] + offset;
            m.learn(g, raw);
        }
        return m;
    }

    public static void main(String[] a) {
        eq("P", 'P', gear(null, 0, true, false, 0));
        eq("R", 'R', gear(7, 1, false, false, 3));
        eq("N", 'N', gear(6, 2, false, true, 0));
        eq("D", 'D', gear(5, 3, false, false, 60));
        eq("알림만 있는 D", 'D', gear(5, null, false, false, 60));
        eq("알림이 0에 멈춘 차", 'D', gear(0, 5, false, false, 60));
        eq("아무것도 없음", '-', gear(null, null, null, null, 0));
        eq("0인데 P 아님", '-', gear(0, 0, false, false, 0));
        eq("달리는데 P", '-', gear(0, 0, true, false, 60));
        eq("서로 다름", '-', gear(5, 7, false, false, 10));
        eq("P와 D가 어긋남", '-', gear(5, 5, true, false, 0));
        eq("N 신호가 늘 켜진 차", '-', gear(5, 5, false, true, 60));
        eq("모르는 값", '-', gear(9, 12, false, false, 10));

        eq("주차 브레이크 걸림", true, Brake.of(1, 0));
        for (Integer v : new Integer[] {null, 0, 2, 255}) eq("주차 브레이크 모르는 값 " + v, true, Brake.of(v, 0) == null);
        eq("달리는데 걸림", true, Brake.of(1, 60) == null);

        eq("그대로 맞는 값", 1, drive(new float[] {0, 1}, 0).source);
        SpeedMatch half = drive(new float[] {0, 2}, 0);
        eq("두 배로 오는 값", 1, half.source); eq("두 배 배율", .5f, half.factor);
        eq("계기판처럼 3 높은 값", 0, drive(new float[] {1}, 3).source);
        eq("마일 값은 안 씀", -1, drive(new float[] {.621f}, 0).source);
        eq("없는 값", -1, drive(new float[] {Float.NaN, 0}, 0).source);
        SpeedMatch still = new SpeedMatch(1);
        for (int i = 0; i < 100; i++) still.learn(50, new Float[] {50f});
        eq("멈춘 값이 우연히 같음", -1, still.source);
        SpeedMatch m = drive(new float[] {1}, 0);
        for (int i = 0; i < 9; i++) m.learn(50, new Float[] {0f});
        eq("잠깐 어긋남은 유지", 0, m.source);
        for (int i = 0; i < 5; i++) m.learn(50, new Float[] {0f});
        eq("계속 어긋나면 버림", -1, m.source);
        for (String w : new String[] {"getAutoHoldStatus", "AVH_LAMP", "CF_Avh_Stat", "BRAKE_HOLD"}) eq(w, true, CarNames.HOLD.matcher(w).find());
        for (String w : new String[] {"threshold", "placeholder", "ViewHolder"}) eq(w, false, CarNames.HOLD.matcher(w).find());

        CoverRule r = new CoverRule();
        eq("첫 곡", true, r.dropFor("가", 0));
        r.loaded("1", 1000);
        eq("같은 곡은 유지", false, r.dropFor("가", 1500));
        eq("곡이 빨리 넘어가도 앞 곡 표지는 버림", true, r.dropFor("나", 2000));
        r.loaded("2", 3000); r.loaded("2", 7000);
        eq("같은 표지를 다시 받은 것은 다음 곡 것이 아님", true, r.dropFor("다", 8000));
        r.loaded("3", 9000); r.loaded("4", 60000);
        eq("먼저 온 다음 곡 표지는 유지", false, r.dropFor("라", 61000));
        eq("그다음 곡에서는 버림", true, r.dropFor("마", 61500));
        r.loaded("5", 100000);
        eq("늦게 온 표지도 3초 안에 바뀌면 다음 곡 것", false, r.dropFor("바", 101000));
        r.loaded("6", 200000);
        eq("오래된 표지는 버림", true, r.dropFor("사", 210000));
        eq("곡 이름 모름", false, r.dropFor(null, 211000));

        eq("이름으로 찾은 번호", 9, Codes.of(Moved.class, "onDatcStatus", 3));
        eq("이름이 없으면 안 씀", Codes.NONE, Codes.of(Moved.class, "onDatc", 3));
        eq("번호표가 지워진 차", 3, Codes.of(Object.class, "onDatcStatus", 3));
        eq("섭씨 차", 7.5f, Outside.celsius(7.5f, 0, -40f, 0));
        eq("섭씨 차 영하", -12f, Outside.celsius(-12f, 0, -40f, 255));
        eq("0도", 0f, Outside.celsius(0f, 0, -40f, 0));
        eq("화씨 차", 25f, Outside.celsius(-40f, 255, 77f, 0));
        eq("아직 값 없음", Float.NaN, Outside.celsius(-40f, 0, -40f, 0));
        eq("못 쓰는 값", Float.NaN, Outside.celsius(20f, 255, 68f, 255));
        eq("상태 항목이 없는 차", 20f, Outside.celsius(20f, null, null, null));
        eq("항목이 모두 없음", Float.NaN, Outside.celsius(null, null, null, null));
        eq("터무니없는 값", Float.NaN, Outside.celsius(87.5f, 0, 400f, 0));
        CheckLog log = new CheckLog();
        java.util.Map<String, String> v = new java.util.LinkedHashMap<>();
        v.put("가", "1"); v.put("나", "2");
        log.step("P", v);
        v.put("나", "3");
        log.step("R", v);
        eq("단계는 바뀐 값만", "## P\n가=1\n나=2\n## R\n나=3\n", log.steps());
        log.startDrive(false);
        for (int i = 0; i < 1800; i++) log.sample(i + " x");
        String[] lines = log.drive().split("\n");
        eq("오래 달려도 줄 수가 넘지 않음", true, lines.length <= CheckLog.SAMPLES && lines.length >= CheckLog.SAMPLES / 2);
        eq("처음부터 끝까지 남음", true, lines[0].equals("0 x") && Integer.parseInt(lines[lines.length - 1].split(" ")[0]) >= 1700);
        int gap = Integer.parseInt(lines[1].split(" ")[0]);
        boolean even = true;
        for (int i = 0; i < lines.length; i++) even &= lines[i].equals(i * gap + " x");
        eq("간격이 고름", true, even);
        log.startDrive(false);
        for (int i = 0; i < 50; i++) log.change(i, "gear", "" + i);
        eq("자주 바뀌는 값은 몇 번만", CheckLog.EVENTS_EACH + 1, log.drive().split("\n").length);
        eq("모두 몇 번인지는 남김", true, log.drive().contains("gear 모두 50번"));
        log.startDrive(true);
        eq("이어서 하면 앞 기록 유지", true, log.drive().startsWith("0 gear=0"));

        java.util.Random random = new java.util.Random(1);
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 3000; i++) longText.append((char) ('가' + random.nextInt(2000)));
        for (String p : Pieces.of(longText.toString())) { eq("조각 길이", true, p.length() <= Qr.MOST); eq("그림 크기", Qr.SIZE, Qr.of(p).length); }
        System.out.println(count + "개 중 실패 " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }
}
