#!/usr/bin/env bash
# APK 빌드 (Git Bash). Gradle 없이 이미 설치된 안드로이드 SDK와 Android Studio의 자바만 쓴다.
# 사용: ./build.sh            → out/CarLauncher.apk
#       ./build.sh <소스 폴더> <이름>  → 시험용 앱 등 다른 소스
#       ./build.sh app/src/main FakeCar test/fakecar  → 가짜 차 값을 넣은 시험용 (같은 이름의 파일은 바꿔 넣음)
set -euo pipefail
cd "$(dirname "$0")"
SRC=${1:-app/src/main}; NAME=${2:-CarLauncher}; OVERLAY=${3:-}
SDK=$(cygpath -m "$LOCALAPPDATA/Android/Sdk"); BT=$SDK/build-tools/36.0.0; JAR=$SDK/platforms/android-34/android.jar
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"
W=build/$NAME; rm -rf "$W"; mkdir -p "$W/classes" "$W/dex" "$W/gen" "$W/src" "$W/stubs" out
cp -r "$SRC/java/." "$W/src"; if [ -n "$OVERLAY" ]; then cp -r "$OVERLAY/." "$W/src"; fi
RES=(); if [ -d "$SRC/res" ]; then "$BT/aapt2" compile --dir "$SRC/res" -o "$W/res.zip"; RES=("$W/res.zip"); fi
"$BT/aapt2" link -o "$W/base.apk" -I "$JAR" --manifest "$SRC/AndroidManifest.xml" --java "$W/gen" \
  --min-sdk-version 17 --target-sdk-version 34 --version-code 3 --version-name 0.3 "${RES[@]}"
# 차에만 있는 순정 클래스의 모양. 컴파일에만 쓰고 APK에는 넣지 않는다
if [ -d "$SRC/stubs" ]; then "$JAVA_HOME/bin/javac" -nowarn --release 8 -Xlint:-options -encoding UTF-8 -d "$W/stubs" $(find "$SRC/stubs" -name '*.java'); fi
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 --release 8 -Xlint:-options -cp "$JAR;$W/stubs" -d "$W/classes" $(find "$W/src" "$W/gen" -name '*.java')
"$JAVA_HOME/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 17 --lib "$JAR" --classpath "$W/stubs" --output "$W/dex" $(find "$W/classes" -name '*.class')
cp "$W/base.apk" "$W/unsigned.apk"; "$JAVA_HOME/bin/jar" uf "$W/unsigned.apk" -C "$W/dex" classes.dex
"$BT/zipalign" -f 4 "$W/unsigned.apk" "$W/aligned.apk"
# 시험용 서명 (Android Studio 기본 디버그 키). v1 서명도 넣어야 옛 안드로이드에 설치된다
"$JAVA_HOME/bin/java" -jar "$BT/lib/apksigner.jar" sign --ks "$(cygpath -m ~/.android/debug.keystore)" --ks-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true --out "out/$NAME.apk" "$W/aligned.apk"
rm -f "out/$NAME.apk.idsig"; ls -l "out/$NAME.apk"
