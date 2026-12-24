package com.hkmc.datc;
import android.os.*;
/** 자리도 알려진 순서와 다르다. */
public class DatcStatus implements Parcelable {
    private final int op, ac, auto, blower, stateC, stateF; private final float c, f;
    public DatcStatus(int op, int ac, int auto, int blower, float c, int stateC, float f, int stateF) { this.op = op; this.ac = ac; this.auto = auto; this.blower = blower; this.c = c; this.stateC = stateC; this.f = f; this.stateF = stateF; }
    public int getOperationStatus() { return op; } public int getAirconOnOff() { return ac; } public int getAuto() { return auto; } public int getMainBlowerLevel() { return blower; }
    public float getAmbientTempC() { return c; } public int getAmbientTempStateC() { return stateC; } public float getAmbientTempF() { return f; } public int getAmbientTempStateF() { return stateF; }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel p, int flags) { p.writeFloat(c); p.writeInt(stateC); p.writeFloat(f); p.writeInt(stateF); p.writeInt(blower); p.writeInt(auto); p.writeInt(ac); p.writeInt(op); }
    public static final Creator<DatcStatus> CREATOR = new Creator<DatcStatus>() {
        @Override public DatcStatus createFromParcel(Parcel p) { float c = p.readFloat(); int sc = p.readInt(); float f = p.readFloat(); int sf = p.readInt(), b = p.readInt(), au = p.readInt(), ac = p.readInt(); return new DatcStatus(p.readInt(), ac, au, b, c, sc, f, sf); }
        @Override public DatcStatus[] newArray(int n) { return new DatcStatus[n]; }
    };
}
