package kr.carlauncher.home;

/** 여러 신호를 맞춰 기어 위치를 정한다. 서로 어긋나거나 모르는 값이면 틀린 글자 대신 0(모름). */
final class Gear {
    /**
     * @param micom   순정 알림 값 (5 D, 6 N, 7 R). 0은 '아직 안 옴'일 수 있어 P로 보지 않는다
     * @param raw     계기판용 값 (0 P, 1·7 R, 2·6 N, 3·5 D)
     * @param park    P인지
     * @param neutral N인지
     */
    static char of(Integer micom, Integer raw, Boolean park, Boolean neutral, int kmh) {
        boolean moving = kmh > 5;
        char a = letter(micom), b = letter(raw);
        if (a == 'P') a = 0;
        if (a != 0 && b != 0 && a != b) return 0;
        char gear = a != 0 ? a : b;
        if (Boolean.TRUE.equals(park)) return moving || (gear != 0 && gear != 'P') ? 0 : 'P';
        if (Boolean.TRUE.equals(neutral)) return gear != 0 && gear != 'N' ? 0 : 'N';
        if (gear == 'P') return park == null && !moving ? 'P' : 0;
        if (gear == 'N' && neutral != null) return 0;
        return gear;
    }

    private static char letter(Integer value) {
        if (value == null) return 0;
        switch (value) {
            case 0: return 'P';
            case 1: case 7: return 'R';
            case 2: case 6: return 'N';
            case 3: case 5: return 'D';
            default: return 0;
        }
    }

    private Gear() { }
}
