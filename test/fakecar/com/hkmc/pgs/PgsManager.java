package com.hkmc.pgs;
import android.content.Context;
import kr.carlauncher.FakeCar;
public class PgsManager {
    public PgsManager(Context c) { FakeCar.listen(c); }
    public boolean getGearPStatus() { return FakeCar.i("park") == 1; } public boolean isGearNState() { return FakeCar.i("neutral") == 1; }
}
