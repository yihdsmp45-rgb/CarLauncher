#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
J="C:/Program Files/Android/Android Studio/jbr/bin"; S=app/src/main/java/kr/carlauncher
rm -rf build/unit; mkdir -p build/unit
"$J/javac" -encoding UTF-8 -d build/unit $S/Gear.java $S/Brake.java $S/SpeedMatch.java $S/CarNames.java $S/CoverRule.java $S/Codes.java $S/Outside.java $S/CheckLog.java $S/Qr.java $S/Pieces.java test/unit/kr/carlauncher/LogicTest.java
"$J/java" -Dstdout.encoding=UTF-8 -cp build/unit kr.carlauncher.LogicTest
