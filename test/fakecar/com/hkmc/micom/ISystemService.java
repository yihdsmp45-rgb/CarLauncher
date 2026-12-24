package com.hkmc.micom;
import kr.carlauncher.FakeCar;
public interface ISystemService {
    int getEPBStatus(); int getGearPStatus();
    class Stub { public static ISystemService asInterface(android.os.IBinder b) { return new P(); } }
    class P implements ISystemService {
        public int getEPBStatus() { return FakeCar.i("epb"); } public int getGearPStatus() { return FakeCar.i("park"); }
    }
}
