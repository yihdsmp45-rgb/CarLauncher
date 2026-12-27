package kr.carlauncher;

import android.content.*;
import android.os.*;
import com.hkmc.micom.VehicleInfoListener;
import java.util.HashMap;
import java.util.Map;

/**
 * 시험용 차. adb로 값을 바꾼다: adb shell am broadcast -a fake --es gear 5 --es speed 62
 * 키: speed fuel gear park neutral epb seat seat2 mode avh op ac auto fan t1 t2 out outstate outf bat blocked micom
 */
public class FakeCar extends BroadcastReceiver {
    static final Map<String, String> V = new HashMap<>();
    static final Map<String, IBinder> LISTENERS = new HashMap<>();
    static final Binder ALIVE = new Binder();
    public static VehicleInfoListener gearListener;
    static boolean on;
    static { for (String s : "speed=0 fuel=62 gear=0 park=1 neutral=0 epb=1 seat=7 seat2=4 mode=54 avh=0 op=1 ac=1 auto=0 fan=3 t1=22 t2=23.5 out=-3.5 outstate=0 outf=-40 bat=82 blocked=0".split(" ")) V.put(s.split("=")[0], s.split("=")[1]); }

    public static void listen(Context c) {
        if (on) return;
        on = true;
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(new FakeCar(), new IntentFilter("fake"), Context.RECEIVER_EXPORTED);
        else c.registerReceiver(new FakeCar(), new IntentFilter("fake"));
    }

    public static float f(String k) { if (i0("blocked") == 1) throw new SecurityException("시험"); return Float.parseFloat(V.get(k)); }
    public static int i(String k) { return (int) f(k); }
    private static int i0(String k) { return Integer.parseInt(V.get(k)); }

    @Override public void onReceive(Context c, Intent in) {
        for (String k : in.getExtras().keySet()) V.put(k, "" + in.getExtras().get(k));
        if (in.hasExtra("micom") && gearListener != null) gearListener.onGearStatus(i0("micom"));
        for (IBinder l : LISTENERS.values()) tell(l);
    }

    static void tell(IBinder l) {
        Parcel p = Parcel.obtain();
        p.writeInterfaceToken("com.hkmc.datc.IDATCListener");
        p.writeInt(1);
        new com.hkmc.datc.DatcStatus(i0("op"), i0("ac"), i0("auto"), i0("fan") == 0 ? 0 : i0("fan") + 1,
                Float.parseFloat(V.get("out")), i0("outstate"), Float.parseFloat(V.get("outf")), 0).writeToParcel(p, 0);
        Parcel t = Parcel.obtain();
        t.writeInterfaceToken("com.hkmc.datc.IDATCListener");
        float a = Float.parseFloat(V.get("t1")), b = Float.parseFloat(V.get("t2"));
        for (float v : new float[] {a, 0, b, 0, 0, 0, 0}) { t.writeFloat(v); t.writeInt(0); }
        try { l.transact(9, p, null, IBinder.FLAG_ONEWAY); l.transact(4, t, null, IBinder.FLAG_ONEWAY); } catch (RemoteException e) { }
        p.recycle(); t.recycle();
    }

    static final Binder DATC = new Binder() {
        @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags) {
            in.enforceInterface("com.hkmc.datc.IDATCService");
            IBinder l = in.readStrongBinder();
            android.util.Log.i("FakeCar", "datc " + code);
            if (code == 1) throw new IllegalStateException("공조 명령을 부르면 안 됨");
            if (code == 5) { LISTENERS.put("a", l); new Handler(Looper.getMainLooper()).post(() -> tell(l)); } else LISTENERS.clear();
            out.writeNoException();
            return true;
        }
    };
}
