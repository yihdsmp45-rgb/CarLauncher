package kr.carlauncher;

import android.os.IBinder;

final class Services {
    static IBinder find(String name) { return name.endsWith("datc") ? FakeCar.DATC : FakeCar.ALIVE; }
}
