package kr.carlauncher;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * 공조의 지금 상태와 바깥 온도. 순정 서비스에 알림만 신청하고 명령은 보내지 않는다.
 * 값은 순정 클래스의 이름으로 읽고, 이름이 없는 차에서만 알려진 번호와 자리로 읽는다.
 * 알려진 번호와 자리는 ccnc-gen5w(MIT, Copyright (c) 2026 Jacob Pantuso)의 DatcSource를 참고했다.
 */
final class Climate {
    private static final String SERVICE = "com.hkmc.micom.datc", TYPE = "com.hkmc.datc.IDATCService", LISTENER = "com.hkmc.datc.IDATCListener",
            STATUS = "com.hkmc.datc.DatcStatus";

    volatile String state = "연결 전";
    /** 상태 알림이 온 뒤에만 뜻이 있다. */
    volatile boolean known, on, ac, auto;
    volatile int fan;
    volatile float driver = Float.NaN, passenger = Float.NaN, outside = Float.NaN;
    /** 점검 화면용: 바깥 온도를 못 읽은 이유. */
    volatile String outsideError = "알림 전";

    private IBinder service;
    private int remove;
    private volatile int temperature, status;

    private final Binder listener = new Binder() {
        @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags) throws android.os.RemoteException {
            if (code != temperature && code != status) return super.onTransact(code, in, out, flags);
            try {
                in.enforceInterface(LISTENER);
                if (code == temperature) temperatures(in);
                else status(in);
            } catch (Throwable e) {
                // 모양이 다른 알림이다. 오류를 돌려주면 순정 서비스가 받게 되므로 여기서 버린다
            }
            return true;
        }
    };

    private void temperatures(Parcel in) {
        float[] t = new float[3]; // 운전석 °C, 운전석 °F, 조수석 °C
        for (int i = 0; i < 3; i++) { t[i] = in.readFloat(); in.readInt(); }
        driver = sane(t[0]);
        passenger = sane(t[2]);
    }

    private void status(Parcel in) {
        int start = in.dataPosition();
        if (in.readInt() == 0) return; // 빈 알림
        Integer op = null, cool = null, automatic = null, blower = null;
        try {
            Class<?> type = Class.forName(STATUS);
            Object s = ((Parcelable.Creator<?>) type.getField("CREATOR").get(null)).createFromParcel(in);
            op = whole(type, s, "getOperationStatus");
            cool = whole(type, s, "getAirconOnOff");
            automatic = whole(type, s, "getAuto");
            blower = whole(type, s, "getMainBlowerLevel");
            outside = Outside.celsius(number(type, s, "getAmbientTempC"), whole(type, s, "getAmbientTempStateC"),
                    number(type, s, "getAmbientTempF"), whole(type, s, "getAmbientTempStateF"));
            outsideError = "값 없음";
        } catch (Throwable e) {
            outside = Float.NaN;
            outsideError = CarApi.reason(e);
        }
        if (op == null || cool == null || automatic == null || blower == null) {
            in.setDataPosition(start);
            int[] s = new int[in.dataAvail() / 4];
            for (int i = 0; i < s.length; i++) s[i] = in.readInt();
            if (s.length < 61) return;
            op = s[7];
            cool = s[3];
            automatic = s[6];
            blower = s[14];
        }
        if (op < 0 || op > 2) return;
        on = op == 1;
        ac = cool == 1;
        auto = automatic == 1;
        fan = blower >= 2 && blower <= 9 ? blower - 1 : 0;
        known = true;
    }

    private static Integer whole(Class<?> type, Object status, String method) {
        Object v = get(type, status, method);
        return v instanceof Integer ? (Integer) v : null;
    }

    private static Float number(Class<?> type, Object status, String method) {
        Object v = get(type, status, method);
        return v instanceof Number ? Float.valueOf(((Number) v).floatValue()) : null;
    }

    private static Object get(Class<?> type, Object status, String method) {
        try {
            return type.getMethod(method).invoke(status);
        } catch (Exception e) {
            return null; // 이 차의 순정 클래스에 없는 항목
        }
    }

    private static float sane(float t) { return t > -40 && t < 60 ? t : Float.NaN; }

    /** 끊겼거나 아직이면 연결한다. 작업 스레드에서 여러 번 불러도 된다. */
    void connect() {
        if (service != null && service.isBinderAlive()) return;
        forget();
        try {
            IBinder found = Services.find(SERVICE);
            if (found == null) { state = "서비스 없음"; return; }
            Class<?> stub = Class.forName(TYPE + "$Stub");
            int add = Codes.of(stub, "registerDATCListener", 1);
            remove = Codes.of(stub, "unregisterDATCListener", 2);
            if (add == Codes.NONE || remove == Codes.NONE) { state = "신청 이름 없음"; return; }
            temperature = heard("onTemperatureInformation", 1);
            status = heard("onDatcStatus", 3);
            send(found, add);
            service = found;
            state = "연결됨 (" + add + "·" + remove + " / " + temperature + "·" + status + ")";
        } catch (Throwable e) {
            state = CarApi.reason(e);
        }
    }

    /** 받을 알림의 번호. 순정 클래스가 안 보이면 알려진 번호로 받는다. */
    private static int heard(String name, int usual) {
        try {
            return Codes.of(Class.forName(LISTENER + "$Stub"), name, usual);
        } catch (Throwable e) {
            return usual;
        }
    }

    void disconnect() {
        if (service == null) return;
        try {
            send(service, remove);
        } catch (Throwable e) {
            // 서비스가 먼저 끝난 경우
        }
        forget();
    }

    private void forget() {
        service = null;
        known = false;
        driver = passenger = outside = Float.NaN;
        outsideError = "알림 전";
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
}
