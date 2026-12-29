#!/usr/bin/env bash
# 차량 홈을 만든다 (Git Bash). ./build.sh → out/usb(설치), out/usb-recovery(복구). 유종은 앱에서 고른다
# ./build.sh test → 가짜 차 값을 쓰는 시험용 서비스(build/test-svc.jar)도 만든다
set -euo pipefail
cd "$(dirname "$0")"
SDK=$(cygpath -m "$LOCALAPPDATA/Android/Sdk"); BT=$SDK/build-tools/36.0.0; JAR=$SDK/platforms/android-34/android.jar
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"; J=$JAVA_HOME/bin
JC=("$J/javac" -nowarn -encoding UTF-8 --release 8 -Xlint:-options -cp)
d8() { "$J/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 19 --lib "$JAR" --output "$@"; }
VERSION=$(grep -o 'versionName="[^"]*' app/AndroidManifest.xml | cut -d'"' -f2); CODE=$(grep -o 'versionCode="[^"]*' app/AndroidManifest.xml | cut -d'"' -f2)
grep -q "EXPECTED_APP_VERSION_CODE = $CODE;" svc/java/kr/carlauncher/home/svc/HomeSwitcher.java || { echo "앱과 서비스의 버전 번호가 다릅니다"; exit 1; }
rm -rf out build/{app,base.apk,home}; mkdir -p build/fw/res/values build/shared build/svc build/svc-dex out
"${JC[@]}" "$JAR" -d build/shared $(find shared/java -name '*.java')

svc() { # 이름, 바꿔 넣을 소스
  # 바뀐 소스가 없으면 전에 만든 것을 그대로 쓴다
  if [ -f "build/$1.jar" ] && [ -z "$(find svc shared build.sh ${2:-} -newer "build/$1.jar" -type f)" ]; then return; fi
  local w=build/$1; rm -rf "$w"; mkdir -p "$w/src" "$w/classes" "$w/dex"
  cp -r svc/java/. "$w/src"; [ -z "${2:-}" ] || cp -r "$2/." "$w/src"
  "${JC[@]}" "$JAR;build/shared" -d "$w/classes" $(find "$w/src" -name '*.java')
  d8 "$w/dex" $(find "$w/classes" build/shared -name '*.class'); "$J/jar" cfM "build/$1.jar" -C "$w/dex" classes.dex
}

# 차에만 있는 android:disableSS 속성의 번호를 알려 주는 빈 틀
echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="android" />' > build/fw/AndroidManifest.xml
echo '<resources><attr name="disableSS" format="boolean" /></resources>' > build/fw/res/values/attrs.xml
echo '<resources><public type="attr" name="disableSS" id="0x0101040f" /></resources>' > build/fw/res/values/public.xml
"$BT/aapt" package -f -x -S build/fw/res -M build/fw/AndroidManifest.xml -F build/fw.apk

app() {
  mkdir -p build/app/classes build/app/dex
  "$BT/aapt" package -f -S app/res -A app/assets -M app/AndroidManifest.xml -I "$JAR" -I build/fw.apk -F build/base.apk 2>&1 | { grep -v "W ResourceType" || true; }
  "${JC[@]}" "$JAR;build/shared" -d build/app/classes $(find app/java -name '*.java')
  d8 build/app/dex $(find build/app/classes build/shared -name '*.class')
  "$J/jar" uf build/base.apk -C build/app/dex classes.dex
}

pack() {
  local w=build/home u=out/usb; mkdir -p "$w/pkg/app" "$w/pkg/svc" "$w/pkg/bin" "$w/pkg/scripts" "$u/packages"
  "$BT/zipalign" -f 4 build/base.apk "$w/aligned.apk"
  "$J/java" --enable-native-access=ALL-UNNAMED -jar "$BT/lib/apksigner.jar" sign --ks "$(cygpath -m ~/.android/debug.keystore)" --ks-pass pass:android --min-sdk-version 19 \
    --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false --v4-signing-enabled false --out "$w/pkg/app/CarHome.apk" "$w/aligned.apk"
  sed "s/@VERSION@/$VERSION/g" nemesis/NEMESIS.data.in > "$w/pkg/NEMESIS.data"
  sed "s/@VERSION@/$VERSION/g" nemesis/README_KO.txt > "$u/README_KO.txt"
  cp nemesis/settings.json "$w/pkg/"; cp nemesis/bin/*.sh "$w/pkg/bin/"; cp nemesis/scripts/*.sh "$w/pkg/scripts/"; cp build/svc.jar "$w/pkg/svc/carhome-svc.jar"
  cp LICENSE-Gen5WLauncher.txt "$w/pkg/"; cp LICENSE-Gen5WLauncher.txt "$u/"
  node tools/zip.mjs "$w/pkg" "$u/packages/carhome.zip"
  printf '[nemesis]\nversion=1.0\ntype=install\npath=packages/carhome.zip\n' > "$u/NEMESIS.data"
}

wait_all() { local p; for p in "$@"; do wait "$p"; done; }
svc svc & a=$!; app & b=$!; if [ "${1:-}" = test ]; then svc test-svc test/svc & wait $!; fi; wait_all $a $b
pack
mkdir -p out/usb-recovery; cp recovery/* out/usb-recovery/
./check.sh
