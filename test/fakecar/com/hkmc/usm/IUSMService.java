package com.hkmc.usm;
import kr.carlauncher.FakeCar;
public interface IUSMService {
    int getFrontSeatHeat_DrvState(); int getFrontSeatHeat_AstState();
    class Stub { public static IUSMService asInterface(android.os.IBinder b) { return new P(); } }
    class P implements IUSMService {
        public int getFrontSeatHeat_DrvState() { return FakeCar.i("seat"); } public int getFrontSeatHeat_AstState() { return FakeCar.i("seat2"); }
    }
}
