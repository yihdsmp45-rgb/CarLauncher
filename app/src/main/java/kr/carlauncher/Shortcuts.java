package kr.carlauncher;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 바로가기 칸에 고른 앱을 기억하고 연다. 차마다 앱 이름이 달라 처음 누를 때 직접 고른다. */
final class Shortcuts {
    private final MainActivity activity;
    private final SharedPreferences saved;

    Shortcuts(MainActivity activity) {
        this.activity = activity;
        saved = activity.getSharedPreferences("shortcuts", Context.MODE_PRIVATE);
    }

    void open(String slot, String label) {
        ComponentName app = ComponentName.unflattenFromString(saved.getString(slot, ""));
        if (app == null) {
            choose(slot, label);
            return;
        }
        try {
            activity.startActivity(launch(app));
        } catch (RuntimeException e) { // 지워졌거나 막힌 앱
            activity.say(label + " 앱을 열지 못했습니다. 다시 골라 주세요.");
            choose(slot, label);
        }
    }

    void choose(String slot, String label) {
        PackageManager pm = activity.getPackageManager();
        List<ResolveInfo> apps = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            if (!r.activityInfo.packageName.equals(activity.getPackageName())) apps.add(r);
        if (apps.isEmpty()) {
            activity.say("고를 수 있는 앱이 없습니다.");
            return;
        }
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        CharSequence[] names = new CharSequence[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).loadLabel(pm);
        new AlertDialog.Builder(activity)
                .setTitle(label + " 버튼으로 열 앱")
                .setItems(names, (dialog, i) -> {
                    ComponentName app = new ComponentName(apps.get(i).activityInfo.packageName, apps.get(i).activityInfo.name);
                    saved.edit().putString(slot, app.flattenToString()).apply();
                    activity.say(label + ": " + names[i] + " (길게 누르면 바꿀 수 있습니다)");
                })
                .setNegativeButton("취소", null)
                .show();
    }

    /** 순정 홈 화면으로 나간다. */
    void home() {
        activity.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static Intent launch(ComponentName app) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }
}
