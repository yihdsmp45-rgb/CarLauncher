package kr.carlauncher;

import java.util.ArrayList;
import java.util.List;

/** 읽은 값을 점검 화면과 기록에 함께 쓰는 줄로 만든다: 이름, 값(또는 이유), 읽혔으면 "o". */
final class Values {
    static List<String[]> of(CarData car) {
        List<String[]> rows = new ArrayList<>();
        CarApi.Reading[] s = car.speeds;
        for (int i = 0; i < CarData.SPEED_NAMES.length; i++) row(rows, "속도 · " + CarData.SPEED_NAMES[i], i < s.length ? s[i] : null);
        int g = car.gps.kmh();
        row(rows, "속도 · GPS", g < 0 ? "신호 없음" : g + " km/h", g >= 0);
        row(rows, "쓰는 속도", car.speedInUse(), !car.guessing() && car.kmh() >= 0);
        row(rows, "연료 · 통신", car.hscanFuel);
        row(rows, "연료 · 텔레매틱스", car.tmuFuel);
        row(rows, "기어 · 표시용 값", car.gearRaw);
        row(rows, "기어 · 알림", CarData.micomGear < 0 ? "아직 없음" : "" + CarData.micomGear, CarData.micomGear >= 0);
        row(rows, "기어 · P인지", car.gearPark);
        row(rows, "기어 · N인지", car.gearNeutral);
        row(rows, "주차 브레이크 1", car.systemBrake);
        row(rows, "주차 브레이크 2", car.bcmBrake);
        Climate c = car.climate;
        row(rows, "공조 연결", c.state, c.known);
        row(rows, "공조 값", !c.known ? "알림 전" : (c.on ? "켜짐" : "꺼짐") + " A/C " + (c.ac ? 1 : 0) + " 자동 " + (c.auto ? 1 : 0) + " 바람 " + c.fan, c.known);
        row(rows, "온도 운전석/조수석", Float.isNaN(c.driver) ? "알림 전" : c.driver + " / " + c.passenger, !Float.isNaN(c.driver));
        row(rows, "바깥 온도", Float.isNaN(c.outside) ? c.outsideError : Math.round(c.outside * 10) / 10f + "", !Float.isNaN(c.outside));
        row(rows, "12V 배터리", car.battery12);
        row(rows, "시트 · 운전석", car.driverSeat);
        row(rows, "시트 · 조수석", car.passengerSeat);
        row(rows, "소리 나는 곳", car.mode);
        row(rows, "곡 알림", car.songs.last + (car.songs.count > 0 ? " · " + car.songs.count + "번" : ""), car.songs.count > 0);
        row(rows, "마지막 곡 버튼", car.keys.last, car.keys.last.endsWith("바뀜"));
        row(rows, "앨범 표지", car.covers.state, car.covers.state.startsWith("받음"));
        return rows;
    }

    private static void row(List<String[]> rows, String name, CarApi.Reading r) {
        row(rows, name, r == null ? "읽는 중" : r.toString(), r != null && r.value != null);
    }

    private static void row(List<String[]> rows, String name, String value, boolean ok) { rows.add(new String[] {name, value, ok ? "o" : ""}); }

    private Values() { }
}
