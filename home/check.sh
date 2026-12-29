#!/usr/bin/env bash
# 만든 USB 폴더가 차에서 받아들여지는 모양인지 확인한다. build.sh가 끝에 부른다.
set -euo pipefail
cd "$(dirname "$0")"
BT=$(cygpath -m "$LOCALAPPDATA/Android/Sdk")/build-tools/36.0.0; J="C:/Program Files/Android/Android Studio/jbr/bin"
bad() { echo "확인 실패: $1"; exit 1; }
f=home
  p=build/$f/pkg; apk=$p/app/CarHome.apk
  "$J/java" --enable-native-access=ALL-UNNAMED -jar "$BT/lib/apksigner.jar" verify --min-sdk-version 19 --max-sdk-version 19 "$apk" > /dev/null || bad "$f 서명"
  x=$("$BT/aapt" dump xmltree "$apk" AndroidManifest.xml)
  grep -q '0x0101040f.*0xffffffff' <<< "$x" || bad "$f disableSS"
  grep -q 'android.intent.category.HOME' <<< "$x" || bad "$f HOME"
  "$BT/aapt" dump badging "$apk" 2>/dev/null | grep -q "^package: name='kr.carlauncher.home'" || bad "$f 이름"
  node -e '
    const b=require("fs").readFileSync(process.argv[1]),e=b.length-22;let i=b.readUInt32LE(e+16),n=b.readUInt16LE(e+10);
    if(n!==9)throw Error("파일 수 "+n);
    for(;n--;i+=46+b.readUInt16LE(i+28))if(b.toString("latin1",i,i+4)!=="PK\x01\x02"||b[i+5]||b.readUInt32LE(i+38))throw Error("zip 표시");' "out/usb/packages/carhome.zip" || bad "$f zip"
  "$J/jar" tf "out/usb/packages/carhome.zip" > /dev/null || bad "$f zip 열기"
  grep -q '|' "$p/NEMESIS.data" && bad "$f NEMESIS.data"
  [ "$(grep '^short-desc' "$p/NEMESIS.data" | wc -m)" -le 76 ] || bad "$f 설명 길이"

for s in $(find build/*/pkg out -name '*.sh' -o -name 'NEMESIS.data' -o -name '*.json'); do
  grep -q $'\r' "$s" && bad "$s 줄바꿈"
  case $s in *.sh) sh -n "$s" || bad "$s 문법"; grep -Eq '(^|[[:space:]|;])(awk|sed|perl|python|stat|tr)[[:space:]]' "$s" && bad "$s 차에 없는 명령";; esac
done
grep -rIl 'gen5w_\|com.gen5w\|digilog' app/java svc shared && bad "원본 이름이 남음"
echo "확인 끝: 설치 USB·복구 USB"
