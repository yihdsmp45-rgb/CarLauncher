package com.hkmc.mode;
import android.content.Context;
import kr.carlauncher.FakeCar;
public class ModeManager {
    public ModeManager(Context c) { FakeCar.listen(c); }
    public int getCurrentMode() { return FakeCar.i("mode"); } public void handleKeyForService(int a, int k, int f, int d, int r, boolean v) { FakeCar.i("mode"); android.util.Log.i("FakeCar", "key " + a + " " + Integer.toHexString(k)); }
}
