package kr.carlauncher;

import android.os.IBinder;

/** 차의 순정 서비스를 이름으로 찾는다. 시험 빌드(test/fakecar)는 이 파일만 가짜로 바꾼다. */
final class Services {
    static IBinder find(String name) throws Exception {
        return (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
    }

    private Services() { }
}
