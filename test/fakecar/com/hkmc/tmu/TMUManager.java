package com.hkmc.tmu;
import android.content.Context;
import kr.carlauncher.FakeCar;
public class TMUManager {
    public TMUManager(Context c) { FakeCar.listen(c); }
    public int getCarSpeed() { return 0; } public int getFuelTankRatio() { return FakeCar.i("fuel"); } public void getGearRequest() { throw new IllegalStateException("부르면 안 됨"); }
}
