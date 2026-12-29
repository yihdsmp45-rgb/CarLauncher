#!/system/bin/sh
# Standalone NEMESIS preuninstall hook for 차량 홈 (carlauncher.home).
umask 077

PKG="kr.carlauncher.home"

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

am force-stop "$PKG" >/dev/null 2>&1 || true

# Stop any running carhome-svc daemon process (pure toolbox ps)
ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *carhome-svc*|*HomeSwitcher*)
            kill "$pid" >/dev/null 2>&1 || true
            ;;
    esac
done

case "$(pm path "$PKG" 2>/dev/null)" in
    package:*)
        pm clear "$PKG" >/dev/null 2>&1 || true
        pm uninstall "$PKG" >/dev/null 2>&1 || true
        ;;
esac

# Bring stock launcher to front if Android is running
if [ "$(getprop sys.boot_completed)" = 1 ]; then
    am start -a android.intent.action.MAIN -c android.intent.category.HOME \
        -n com.android.launcher3/com.android.launcher3.view.Launcher >/dev/null 2>&1 || true
fi

rm -f /data/local/tmp/carhome-install.apk /data/local/tmp/carhome-update.apk 2>/dev/null || true
echo "carhome-svc 중지 및 차량 홈 정리 완료 (순정 홈 복구)"
toast "차량 홈 제거 완료 — 순정 홈으로 복구되었습니다"
exit 0
