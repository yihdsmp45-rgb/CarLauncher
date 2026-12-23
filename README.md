# 차량 런처

스포티지 NQ5(2023, Gen5W, NEMESIS 설치됨)용 한 화면 런처. 공조와 미디어를 터치 패널에서 전환하지 않고 같이 보려고 만든다.
순정 홈은 바꾸지 않고 일반 앱으로 연다 (매니페스트에 HOME 카테고리를 일부러 넣지 않음).

## 빌드

Git Bash에서 `./build.sh` → `out/CarLauncher.apk`. Gradle 없이 설치된 안드로이드 SDK(build-tools 36.0.0, platform android-34)와
Android Studio의 자바만 쓴다. 외부 라이브러리 없음, 안드로이드 4.2(API 17)부터. 서명은 Android Studio 디버그 키(시험용).

## 되는 것 / 아직 안 되는 것 (12-23)

- 속도: GPS. 4초 동안 신호가 없으면 `--`. 권한 없음·위치 꺼짐·신호 없음을 나눠 알려 주고 속도 칸을 누르면 권한·설정으로 간다
- 곡 표시·제어: 안드로이드 4.4 이상 + '알림 접근' 허용 (5.0부터 MediaSession, 4.4는 RemoteController). 허용 전이면 제목은 못 읽고 버튼만 미디어 키로 보낸다
- 바로가기: 처음 누르면 열 앱을 고르고, 길게 누르면 바꾼다. 순정 홈은 기기 기본 홈을 연다
- 연료·공조: 자리만 있음(값도 동작도 없음). 차에서 `tools/check-car.cmd`(읽기 전용)로 방법을 확인한 뒤 연결한다. CAN에 직접 신호를 보내지 않는다

## 시험

- `./build.sh test/fakeplayer FakePlayer` → 소리 없이 재생 상태만 알리는 시험용 앱
- 가상 기기 `12.3_Display`(안드로이드 16 Automotive, 1920×720)에서 확인. 이 가상 기기는 앱 창 폭이 고정이라 다른 화면 크기는 시험하지 못했다
- 안드로이드 4.4.2 가상 기기(구글 `system-images;android-19;default;x86`)에서도 확인: 곡 표시·버튼, 바로가기, 홈, 1920×720·1280×720·800×480.
  이 이미지는 한글 글꼴이 없고(시험 때 따로 얹음) GPS 속도를 노트 그대로 m/s로 넘겨 속도가 1.94배로 나온다. 앱 문제가 아니다
- `./build.sh test/oldplayer OldPlayer` → 4.4 방식 시험용 재생 앱
- 실제 폰·차는 아직 시험하지 못했다

## 차에 설치

`./pack-usb.sh` → `out/usb` 안의 것을 USB 맨 위에 복사 → 내비에 꽂고 NEMESIS 설치 확인. 스크립트나 시스템 변경이 없는 앱 패키지다.
내비가 OEM 목록에 없는 서명을 거부해서(NEMESIS 문서 Packages §3) `adb install` 대신 이 방법을 쓴다. 지울 때는 Manager > My Packages > Uninstall.
문서로 보아 내비는 KitKat(4.4)이다. 순정 미디어 앱이 곡 정보를 표준 방식으로 알리는지는 차에서 봐야 한다.
