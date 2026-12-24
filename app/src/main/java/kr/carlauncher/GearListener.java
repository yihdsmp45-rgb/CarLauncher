package kr.carlauncher;

import com.hkmc.micom.VehicleInfoListener;

/** 순정 기어 알림을 받는다. 이 차에 순정 클래스가 있을 때만 CarData가 이름으로 불러온다. */
public class GearListener extends VehicleInfoListener {
    @Override public void onGearStatus(int gear) { CarData.micomGear = gear; }
}
