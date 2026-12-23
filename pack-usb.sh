#!/usr/bin/env bash
# APK를 NEMESIS 패키지로 묶어 USB에 그대로 복사할 폴더(out/usb)를 만든다. 스크립트·시스템 변경은 넣지 않는다.
set -euo pipefail
cd "$(dirname "$0")"
./build.sh
JAR="C:/Program Files/Android/Android Studio/jbr/bin/jar"
rm -rf build/package out/usb; mkdir -p build/package/app out/usb/packages
cp nemesis/NEMESIS.data build/package/; cp out/CarLauncher.apk build/package/app/
"$JAR" cfM out/usb/packages/carlauncher.zip -C build/package NEMESIS.data -C build/package app/CarLauncher.apk
cp nemesis/usb-NEMESIS.data out/usb/NEMESIS.data
