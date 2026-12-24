package com.hkmc.telematics.hscan.tm_interface;
import kr.carlauncher.FakeCar;
public interface ITM_HSCANService {
    float getCarSpeed(byte u); int getFuelLevel(); int getGearPosition(); int getAutoHoldStatus(); int getBatSoc();
    class Stub { public static ITM_HSCANService asInterface(android.os.IBinder b) { return new P(); } }
    class P implements ITM_HSCANService {
        public int getBatSoc() { return FakeCar.i("bat"); }
        public float getCarSpeed(byte u) { return FakeCar.f("speed"); } public int getFuelLevel() { return FakeCar.i("fuel"); } public int getGearPosition() { return FakeCar.i("gear"); } public int getAutoHoldStatus() { return FakeCar.i("avh"); }
    }
}
