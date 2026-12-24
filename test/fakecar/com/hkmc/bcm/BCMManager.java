package com.hkmc.bcm;
import android.content.Context;
import kr.carlauncher.FakeCar;
public class BCMManager {
    public BCMManager(Context c) { FakeCar.listen(c); }
    public float getSpeed_KMHUnit() { return FakeCar.f("speed") * 2; } public int getEpbStatus() { return FakeCar.i("epb"); } public int getBrakeNotchStatus() { return 0; }
}
