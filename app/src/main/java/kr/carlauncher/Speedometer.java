package kr.carlauncher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;

/** GPS 속도. 신호가 끊기면 옛 속도를 계속 보여 주지 않고 '모름'(-1)으로 바꾼다. */
final class Speedometer implements LocationListener {
    private static final long STALE_MS = 4000;

    private final Context context;
    private final LocationManager manager;
    private volatile float metersPerSecond;
    private volatile long receivedAt = -1;
    /** 속도가 든 신호를 받은 횟수. */
    volatile int fixes;
    private int users;

    Speedometer(Context context) {
        this.context = context;
        manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
    }

    boolean allowed() {
        return context.checkPermission(Manifest.permission.ACCESS_FINE_LOCATION, Process.myPid(), Process.myUid())
                == PackageManager.PERMISSION_GRANTED;
    }

    /** 기기의 위치(GPS)가 켜져 있는지. */
    boolean enabled() {
        return manager != null && manager.isProviderEnabled(LocationManager.GPS_PROVIDER);
    }

    void start() {
        users++;
        if (manager == null || !allowed() || !manager.getAllProviders().contains(LocationManager.GPS_PROVIDER)) return;
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
    }

    void stop() {
        if (--users > 0) return;
        if (manager != null) manager.removeUpdates(this);
        receivedAt = -1;
    }

    /** km/h. 모르면 -1. */
    int kmh() {
        return Math.round(exact());
    }

    float exact() {
        if (receivedAt < 0 || SystemClock.elapsedRealtime() - receivedAt > STALE_MS) return -1;
        return metersPerSecond * 3.6f;
    }

    @Override public void onLocationChanged(Location location) {
        if (!location.hasSpeed()) return;
        metersPerSecond = location.getSpeed();
        receivedAt = SystemClock.elapsedRealtime();
        fixes++;
    }

    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { receivedAt = -1; }
}
