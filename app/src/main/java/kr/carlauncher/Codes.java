package kr.carlauncher;

import java.lang.reflect.Field;

/** 순정 서비스의 기능 번호를 이름으로 찾는다. 번호는 펌웨어마다 다를 수 있어 그대로 믿으면 다른 기능을 부르게 된다. */
final class Codes {
    static final int NONE = -1;
    private static final String PREFIX = "TRANSACTION_";

    /**
     * @param stub  이 차의 순정 Stub 클래스
     * @param usual 번호표가 아예 지워진 차에서 쓸, 다른 차에서 알려진 번호
     * @return 번호표는 있는데 그 이름이 없으면 NONE
     */
    static int of(Class<?> stub, String name, int usual) {
        boolean any = false;
        for (Field f : stub.getDeclaredFields()) {
            if (!f.getName().startsWith(PREFIX)) continue;
            any = true;
            if (!f.getName().equals(PREFIX + name)) continue;
            try {
                f.setAccessible(true);
                return f.getInt(null);
            } catch (Exception e) {
                return NONE;
            }
        }
        return any ? NONE : usual;
    }

    private Codes() { }
}
