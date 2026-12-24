package kr.carlauncher;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import java.lang.reflect.Field;
import java.util.Locale;

/**
 * 공조의 지금 상태. 순정 서비스에 알림만 신청하고 명령은 보내지 않는다.
 * 서비스 번호와 값의 자리는 ccnc-gen5w(MIT, Copyright (c) 2026 Jacob Pantuso)의 DatcSource를 참고했다.
 */
final class Climate {
    private static final String SERVICE = "com.hkmc.micom.datc", TYPE = "com.hkmc.datc.IDATCService", LISTENER = "com.hkmc.datc.IDATCListener";
    private static final int ADD = 1, REMOVE = 2, TEMPERATURE = 1, STATUS = 3;

    volatile String state = "연결 전";
    /** 상태 알림이 온 뒤에만 뜻이 있다. */
    volatile boolean known, on, ac, auto;
    volatile int fan;
    volatile float driver = Float.NaN, passenger = Float.NaN;

    private IBinder service;

    private final Binder listener = new Binder() {
        @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags) throws android.os.RemoteException {
            if (code == TEMPERATURE) {
                in.enforceInterface(LISTENER);
                float[] f = new float[3]; // 운전석 °C, 운전석 °F, 조수석 °C
                for (int i = 0; i < 3; i++) { f[i] = in.readFloat(); in.readInt(); }
                driver = sane(f[0]);
                passenger = sane(f[2]);
                return true;
            }
            if (code == STATUS) {
                in.enforceInterface(LISTENER);
                int[] s = new int[in.dataAvail() / 4];
                for (int i = 0; i < s.length; i++) s[i] = in.readInt();
                status(s);
                return true;
            }
            return super.onTransact(code, in, out, flags);
        }
    };

    private void status(int[] s) {
        if (s.length < 61 || s[0] == 0 || s[7] < 0 || s[7] > 2) return;
        on = s[7] == 1;
        ac = s[3] == 1;
        auto = s[6] == 1;
        fan = s[14] >= 2 && s[14] <= 9 ? s[14] - 1 : 0;
        known = true;
    }

    private static float sane(float t) { return t > -40 && t < 60 ? t : Float.NaN; }

    /** 끊겼거나 아직이면 연결한다. 작업 스레드에서 여러 번 불러도 된다. */
    void connect() {
        if (service != null && service.isBinderAlive()) return;
        forget();
        try {
            IBinder found = Services.find(SERVICE);
            if (found == null) { state = "서비스 없음"; return; }
            if (!numbered(ADD) || !numbered(REMOVE)) { state = "번호가 다름"; return; }
            send(found, ADD);
            service = found;
            state = "연결됨";
        } catch (Throwable e) {
            state = CarApi.reason(e);
        }
    }

    void disconnect() {
        if (service == null) return;
        try {
            send(service, REMOVE);
        } catch (Throwable e) {
            // 서비스가 먼저 끝난 경우
        }
        forget();
    }

    private void forget() {
        service = null;
        known = false;
        driver = passenger = Float.NaN;
        state = "연결 전";
    }

    private void send(IBinder to, int code) throws android.os.RemoteException {
        Parcel in = Parcel.obtain(), out = Parcel.obtain();
        try {
            in.writeInterfaceToken(TYPE);
            in.writeStrongBinder(listener);
            in.writeStrongBinder(listener);
            to.transact(code, in, out, 0);
            out.readException();
        } finally {
            in.recycle();
            out.recycle();
        }
    }

    /** 이 차에서도 그 번호가 알림 신청·해제인지. 펌웨어마다 번호가 달라 다른 기능을 부르지 않게 먼저 확인한다. */
    private static boolean numbered(int code) {
        try {
            boolean any = false;
            for (Field f : Class.forName(TYPE + "$Stub").getDeclaredFields()) {
                if (!f.getName().startsWith("TRANSACTION_")) continue;
                any = true;
                f.setAccessible(true);
                String name = f.getName().toLowerCase(Locale.US);
                if (f.getInt(null) == code) return name.contains("listener") || name.contains("regist") || name.contains("callback");
            }
            return !any;
        } catch (Throwable e) {
            return false;
        }
    }
}
