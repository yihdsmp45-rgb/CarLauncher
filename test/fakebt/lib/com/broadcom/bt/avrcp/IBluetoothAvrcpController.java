package com.broadcom.bt.avrcp;

import android.os.IBinder;
import android.os.Parcel;

/** 시험용 com.broadcom.bt.jar에 넣는 클래스. */
public interface IBluetoothAvrcpController {
    void sendBTAudioCommand(int command, int extra) throws Exception;

    abstract class Stub implements IBluetoothAvrcpController {
        public static IBluetoothAvrcpController asInterface(final IBinder b) {
            return new IBluetoothAvrcpController() {
                @Override public void sendBTAudioCommand(int command, int extra) throws Exception {
                    Parcel in = Parcel.obtain(), out = Parcel.obtain();
                    in.writeInterfaceToken("com.broadcom.bt.avrcp.IBluetoothAvrcpController");
                    in.writeInt(command);
                    in.writeInt(extra);
                    b.transact(1, in, out, 0);
                    out.readException();
                }
            };
        }
    }
}
