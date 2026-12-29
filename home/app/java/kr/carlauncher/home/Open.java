package kr.carlauncher.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;
import kr.carlauncher.home.ipc.MediaInfoStore;
import kr.carlauncher.home.ipc.SwitcherClient;

/** 바로가기. 앱이 직접 못 여는 순정 화면은 서비스에 부탁해 연다. 화면 이름은 Gen5WLauncher에서 가져왔다. */
final class Open {
    private static final String[] AUTO = {"com.google.android.projection.sink", ".ui.MainActivity"};
    private static final String[] CARPLAY = {"com.daudio.app.dipo", ".ui.DipoActivity"};
    private static final String[] CONNECT = {"com.daudio.app.phoneprojection", ".settings.ui.DeviceConnectionSettings"};

    static void projection(Context c, String phone) {
        String last = MediaInfoStore.lastProjectionSource();
        if ("connected".equals(phone)) first(c, "안드로이드 오토", AUTO, CARPLAY, CONNECT);
        else if ("carplay".equals(last)) first(c, "카플레이", CARPLAY, AUTO, CONNECT);
        else if ("aa".equals(last)) first(c, "안드로이드 오토", AUTO, CARPLAY, CONNECT);
        else first(c, "안드로이드 오토", CONNECT, AUTO, CARPLAY); // 아직 이어진 폰이 없으면 연결 화면
    }

    static void navi(Context c) { first(c, "내비", new String[] {"com.mnsoft.navi", ".NaviApp"}, new String[] {"com.mnsoft.navi", ".MapApp"}); }

    static void phone(Context c) { first(c, "전화", new String[] {"com.hkmc.bluetooth", "com.android.contacts.DialtactsActivity"}); }

    static void radio(Context c) {
        first(c, "라디오", new String[] {"com.hkmc.av.app.radioge", ".RadioMainActivity"},
                new String[] {"com.hkmc.av.app.radiona", ".RadioMainActivity"}, new String[] {"com.hkmc.av.app.radiodrm", ".RadioMainActivity"});
    }

    /** 순정 홈은 뒤에 켜져 있을 때가 많다. HOME 표시를 주고 화면이 아닌 앱 이름으로 불러야 그때도 앞으로 나온다. */
    static void stockHome(Context c) {
        try {
            c.getApplicationContext().startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .setClassName("com.android.launcher3", "com.android.launcher3.view.Launcher"));
        } catch (RuntimeException e) {
            say(c, "이 차에 순정 홈 화면이 없습니다");
        }
    }

    private static void first(Context c, String name, String[]... screens) {
        for (String[] s : screens) {
            ComponentName screen = new ComponentName(s[0], s[1].startsWith(".") ? s[0] + s[1] : s[1]);
            try {
                c.getPackageManager().getActivityInfo(screen, 0);
            } catch (Exception e) {
                continue; // 이 차에 없는 화면
            }
            try {
                c.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) { // 밖에서 못 열게 막힌 화면
                SwitcherClient.runRootAmAsync("start", screen.getPackageName(), screen.getClassName(), "", "", "", "",
                        (ok, message) -> { if (!ok) say(c, name + " 화면을 열지 못했습니다"); });
            }
            return;
        }
        for (String[] s : screens) {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(s[0]);
            if (i == null) continue;
            try {
                c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (RuntimeException e) {
                // 다음 것
            }
        }
        say(c, "이 차에 " + name + " 화면이 없습니다");
    }

    private static Toast shown;

    /** 짧은 안내. 버튼을 가리지 않게 곡 카드의 빈 줄에 띄우고, 앞 안내는 바로 지운다. */
    static void say(Context c, String text) {
        float k = c.getResources().getDisplayMetrics().heightPixels / 720f;
        TextView t = new TextView(c);
        t.setText(text);
        t.setSingleLine();
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 25 * k);
        t.setPadding(Math.round(28 * k), Math.round(12 * k), Math.round(28 * k), Math.round(12 * k));
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xF02A363C);
        back.setCornerRadius(16 * k);
        t.setBackground(back);
        if (shown != null) shown.cancel();
        shown = new Toast(c.getApplicationContext());
        shown.setView(t);
        shown.setDuration(Toast.LENGTH_SHORT);
        shown.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, Math.round(250 * k));
        shown.show();
    }

    private Open() { }
}
