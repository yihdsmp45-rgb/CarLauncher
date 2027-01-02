package kr.carlauncher.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import kr.carlauncher.home.ipc.SwitcherClient;

/**
 * 안드로이드 오토·카플레이가 이어져 있으면 내비 같은 순정 화면의 ⌂는 홈을 열지 않고 이 방송만 보낸다(PRIORITY 200).
 * 순정이 화면을 바꾸지 않고 그대로 두면 차량 홈을 연다. 200보다 크면 차가 일부러 막은 것이라 두고, 그대로인지는 서비스가 본다.
 * 이 사정은 gen5w-ccnc-home-theme의 K8 실차 기록에서 알았다.
 */
public final class HomeButton extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        int p = i.getIntExtra("PRIORITY", 0);
        Context app = c.getApplicationContext();
        if (p < 0 || p > 200) { Notes.add(app, "홈 버튼: 차가 막음 " + p); return; }
        PendingResult wait = goAsync(); // 답을 기다리는 동안 앱이 꺼지지 않게
        SwitcherClient.sendAsync("HOME_BUTTON", s -> {
            Notes.add(app, "홈 버튼: " + p + " → " + (s.serviceReachable ? s.ok ? "차량 홈을 엶" : s.message : "서비스 답 없음"));
            if (s.serviceReachable && s.ok) open(app);
            wait.finish();
        });
    }

    static void open(Context c) {
        c.startActivity(new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
