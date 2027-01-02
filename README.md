# 차량 런처

순정 홈을 대신하는 앱(차량 홈, `home/`)의 버전별 변경 내용은 [릴리스 노트](RELEASE_NOTES.md)([English](RELEASE_NOTES_EN.md))에 있습니다.

스포티지 NQ5(2023, Gen5W, NEMESIS 설치됨)용 한 화면 런처. 공조와 미디어를 터치 패널에서 전환하지 않고 같이 보려고 만든다.
순정 홈은 바꾸지 않고 일반 앱으로 연다 (매니페스트에 HOME 카테고리를 일부러 넣지 않음).

## 빌드

Git Bash에서 `./build.sh` → `out/CarLauncher.apk`. Gradle 없이 설치된 안드로이드 SDK(build-tools 36.0.0, platform android-34)와
Android Studio의 자바만 쓴다. 외부 라이브러리 없음, 안드로이드 4.2(API 17)부터. 서명은 Android Studio 디버그 키(시험용).

## 화면에 나오는 것 (0.6, 12-27)

차 값은 순정 서비스를 이름으로 찾아 읽는다(`CarApi`, `CarData`). 스포티지에서 12-26에 연료·P·공조·바깥 온도·운전석 열선이 읽히는 것을 확인했다. 속도, R·N·D, 곡 버튼은 확인 전이고 12V 배터리는 0으로 와 표시하지 않는다. 못 읽으면 `--`로 두고 이유를 [차량 점검]에 보인다.

- 속도: 처음에는 GPS. 달리면서 순정 값 5가지를 GPS와 견줘(`SpeedMatch`) 맞는 것을 찾으면 그 값으로 바꾸고 기억한다. 차에 따라 두 배로 오거나 늘 0인 값이 있어서다
- 기어 P·R·N·D(`Gear`): 여러 신호가 어긋나거나 속도와 안 맞으면 표시하지 않는다. 주차 브레이크(`Brake`)는 확인한 값 1(걸림)만 보이고 풀림은 값을 볼 때까지 `--`. 연료(%)
- 곡: 순정 재생기의 위젯 방송(`CarSongs`) → 안 오면 '알림 접근' 방식(5.0부터 MediaSession, 4.4는 RemoteController)
- 곡 버튼(`CarKeys`): 블루투스·카플레이는 순정 홈과 같은 명령을 재생기에 직접, 나머지는 앞쪽 패널 신호(이전·다음) → 그 길이 없으면 미디어 키. 라디오는 멈춤이 없다.
  차가 신호를 받고도 무시할 수 있어 3초 뒤 곡이 바뀌었는지 [차량 점검]에 남긴다
- 앨범 표지(`Covers`, `CoverRule`): 블루투스 곡만. 순정 블루투스가 `/mnt/bt_cover_art`에 약 5초 두는 파일을 읽어 둔다
- 공조·시트(`Climate`): 상태만 보여 준다. 명령은 보내지 않는다. CAN에도 직접 신호를 보내지 않는다.
  신청·알림 번호는 이름으로 찾고(`Codes`), 이름표가 아예 없는 차에서만 알려진 번호를 쓴다. 값도 순정 `DatcStatus`의 이름으로 읽고 없을 때만 알려진 자리로 읽는다
- 바깥 온도(`Outside`): 공조 알림에 함께 온다. 쓰지 않는 단위는 -40으로 오므로 -40은 모르는 것으로 본다
- 12V 배터리(%): `getBatSoc`. 1~100만 믿는다
- 바로가기: 처음 누르면 열 앱을 고르고, 길게 누르면 바꾼다. 순정 홈은 기기 기본 홈을 연다
- [차량 점검](`AutoCheckActivity`): 안내대로 따라 하면(P·R·N·D, 주차 브레이크, 오토홀드, 곡 버튼) 단계마다 값을 적고(`CheckLog`), 주행 기록을 남긴다. 주행 기록은 다른 화면으로 가거나 앱이 꺼졌다 켜져도 이어지고 1시간이면 멈춘다. 속도가 5km/h를 넘으면 주차 점검과 결과 보기를 막는다
- 점검 결과: USB의 `CarLauncher/check-*.txt`(`Usb`, 다시 읽어 확인한 것만 저장으로 봄)와 QR(`Pieces`, `Qr`). QR 사진은 `tools`에서 `npm install` 뒤 `node tools/read-check.mjs 사진...`으로 읽는다(HEIC도 됨). 위치와 곡 제목은 기록하지 않는다
- [차량 점검 > 자세히 보기](`CheckActivity`): 읽은 값과 이유 / 기어·홀드·브레이크 읽기 항목의 바뀐 값(주행 기록, `Recorder`) / 순정 파일에 있는 관련 이름(`CarNames`). 단수와 오토홀드는 알려진 방법이 없어 이 화면으로 찾는다

순정 서비스 번호·방송 이름·키 값은 ccnc-gen5w(MIT, Copyright (c) 2026 Jacob Pantuso)를, 블루투스·카플레이 이전/다음 번호는 Gen5WLauncher(MIT, Copyright (c) 2026 Gen5WLauncher Contributors)를 참고했다. 앨범 표지 폴더는 k8-nowplaying-overlay의 K8 실차 기록에서 알았다(라이선스가 없어 코드는 쓰지 않음). NEMESIS·HMG-API(AGPL) 등의 코드는 넣지 않았다.
`app/src/main/stubs`는 컴파일에만 쓰는 순정 클래스 모양이다.

## 시험

- `bash test/unit/run.sh` → 기어 판단·속도 고르기·번호 찾기·바깥 온도 계산 시험
- `./build.sh app/src/main FakeCar test/fakecar` → 가짜 차 값을 넣은 시험용 앱. adb 방송으로 값을 바꾼다(`FakeCar.java` 머리말). 공조 번호와 값 자리는 알려진 것과 일부러 다르게 뒀다

- `./build.sh test/fakeplayer FakePlayer` → 소리 없이 재생 상태만 알리는 시험용 앱
- 가상 기기 `12.3_Display`(안드로이드 16 Automotive, 1920×720)에서 확인. 이 가상 기기는 앱 창 폭이 고정이라 다른 화면 크기는 시험하지 못했다
- 안드로이드 4.4.2 가상 기기(구글 `system-images;android-19;default;x86`)에서도 확인: 곡 표시·버튼, 바로가기, 홈, 1920×720·1280×720·800×480.
  이 이미지는 한글 글꼴이 없고(시험 때 따로 얹음) GPS 속도를 노트 그대로 m/s로 넘겨 속도가 1.94배로 나온다. 앱 문제가 아니다
- `./build.sh test/fakebt FakeBt` → 순정 블루투스 자리에 넣는 시험용 재생기(4.4 가상 기기만). `test/fakebt/lib`는 `/system/framework/com.broadcom.bt.jar`로 넣는다
- `./build.sh test/oldplayer OldPlayer` → 4.4 방식 시험용 재생 앱
- 0.6의 QR·USB는 4.4.2 가상 기기에서 확인: 쓸 수 있는 FAT USB, 쓰기 막힌 USB, USB 없음. 비스듬하고 흐리게 만든 사진에서도 QR을 읽음. 차에서 USB에 쓸 수 있는지는 확인 전
- 실제 차에서는 0.4의 '읽은 값' 화면만 확인했다(12-26)

## 차에 설치

`./pack-usb.sh` → `out/usb` 안의 것을 USB 맨 위에 복사 → 내비에 꽂고 NEMESIS 설치 확인. 스크립트나 시스템 변경이 없는 앱 패키지다.
내비가 OEM 목록에 없는 서명을 거부해서(NEMESIS 문서 Packages §3) `adb install` 대신 이 방법을 쓴다. 지울 때는 Manager > My Packages > Uninstall.
문서로 보아 내비는 KitKat(4.4)이다. 순정 미디어 앱이 곡 정보를 표준 방식으로 알리는지는 차에서 봐야 한다.
