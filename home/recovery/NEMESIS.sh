#!/system/bin/sh
# Emergency one-click recovery script for 차량 홈 (carlauncher.home).
# Removes ONLY 차량 홈 and its APK and restores stock home; never modifies /system or other packages.
umask 077

PKG="kr.carlauncher.home"
NPKG="carlauncher.home"

LOG=""
for d in /storage/usb0 /storage/usb1 /storage/usb2 /mnt/media_rw/usb0 /mnt/media_rw/usb1 /mnt/media_rw/usb2 /mnt/usb0 /mnt/usb1; do
    if [ -f "$d/NEMESIS.sh" ] && [ -f "$d/NEMESIS.data" ]; then
        LOG="$d/carhome-recovery.log"
        break
    fi
done

say() {
    echo "[carhome-recovery] $1"
    if [ -n "$LOG" ]; then
        echo "[$(date 2>/dev/null)] $1" >> "$LOG" 2>/dev/null || true
    fi
}

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

say "Starting 차량 홈 recovery"

am force-stop "$PKG" >/dev/null 2>&1 || true
say "Stopped $PKG"

ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *carhome-svc*|*HomeSwitcher*)
            kill "$pid" >/dev/null 2>&1 || true
            say "Stopped daemon pid=$pid"
            ;;
    esac
done

case "$(pm path "$PKG" 2>/dev/null)" in
    package:*)
        pm clear "$PKG" >/dev/null 2>&1 || true
        pm uninstall "$PKG" >/dev/null 2>&1 || true
        say "Uninstalled APK $PKG"
        ;;
    *)
        say "APK $PKG already absent"
        ;;
esac

if [ -d "/data/nemesis/apps/$NPKG" ]; then
    rm -rf "/data/nemesis/apps/$NPKG"
    say "Removed /data/nemesis/apps/$NPKG"
fi

rm -f /data/local/tmp/carhome-install.apk /data/local/tmp/carhome-update.apk 2>/dev/null || true

if [ "$(getprop sys.boot_completed)" = 1 ]; then
    am start -a android.intent.action.MAIN -c android.intent.category.HOME \
        -n com.android.launcher3/com.android.launcher3.view.Launcher >/dev/null 2>&1 || true
    say "Restored stock home"
fi

sync
say "Recovery finished"
toast "차량 홈 제거 및 순정 홈 복구 완료"
exit 0
