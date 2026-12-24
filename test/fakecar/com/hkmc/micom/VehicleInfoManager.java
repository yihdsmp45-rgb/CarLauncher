package com.hkmc.micom;
import android.content.Context;
import kr.carlauncher.FakeCar;
public class VehicleInfoManager {
    public VehicleInfoManager(Context c) { FakeCar.listen(c); }
    public int getVehicleSpeed() { return FakeCar.i("speed"); } public void addListener(VehicleInfoListener l) { FakeCar.gearListener = l; }
}
