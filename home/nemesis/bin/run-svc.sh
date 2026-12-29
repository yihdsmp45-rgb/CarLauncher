#!/system/bin/sh
# Root daemon launcher for NEMESIS [service.0] (carhome-svc, mode=restart).
umask 077

DIR="/data/nemesis/apps/carlauncher.home"
[ -d "$DIR" ] || DIR="$PWD"
JAR="$DIR/svc/carhome-svc.jar"
LOG="/data/local/tmp/carhome.log"

[ -f "$JAR" ] || { echo "[carhome-svc] missing $JAR" >> "$LOG" 2>&1; sleep 5; exit 1; }

# Wait for Android boot completion before accessing PackageManager / OEM Binder services
TRIES=0
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 1
    TRIES=$((TRIES + 1))
    [ "$TRIES" -ge 180 ] && break
done

# Rotate log if larger than ~256 KB (pure mksh + toolbox ls, no awk/stat required)
if [ -f "$LOG" ]; then
    set -- $(ls -l "$LOG" 2>/dev/null)
    SZ="$4"
    case "$SZ" in
        *[!0-9]*|"") ;;
        *)
            if [ "$SZ" -gt 262144 ]; then
                rm -f "$LOG.1" 2>/dev/null || true
                mv "$LOG" "$LOG.1" 2>/dev/null || rm -f "$LOG" 2>/dev/null || true
            fi
            ;;
    esac
fi

export HOMELAUNCHER_DIR="$DIR"
export CLASSPATH="$JAR"
exec /system/bin/app_process -Djava.class.path="$JAR" /system/bin --nice-name=carhome-svc \
    kr.carlauncher.home.svc.HomeSwitcher "$DIR" >> "$LOG" 2>&1
