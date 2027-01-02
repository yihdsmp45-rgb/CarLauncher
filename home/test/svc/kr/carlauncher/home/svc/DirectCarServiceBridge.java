package kr.carlauncher.home.svc;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** 시험용 차. /data/local/tmp/fake.txt의 "키=값"을 그대로 주고, 받은 명령은 fake.log에 적는다. */
final class DirectCarServiceBridge {
    static final class CommandReply {
        final boolean ok;
        final String message;
        CommandReply(boolean ok, String message) { this.ok = ok; this.message = message; }
    }

    private static final String FILE = "/data/local/tmp/fake.txt";

    volatile boolean everything;
    void initDriveFuel(java.io.File dir) { }
    void flushDriveFuel() { }
    void pollTires(long now) { }
    private Integer whole(String k) { String v = read().get(k); return v == null ? null : Integer.valueOf(v); }
    Integer driveMode() { MediaLogTail.ensureStarted(); return whole("fake.mode"); }
    Integer rear() { return whole("fake.rear"); }
    Boolean ready() { String v = read().get("hev.ready"); return v == null ? null : v.equals("1"); }
    Boolean passengerBelt() { String v = read().get("belt.passenger"); return v == null ? null : v.equals("1"); }
    void pollDriveFuelBackground() { }
    String describe(Map<String, String> now) { return "시험 " + now + "\n"; }
    void pollFast(Map<String, String> out) { out.putAll(read()); }
    void pollExtended(Map<String, String> out) { Map<String, String> v = read(); v.remove("speed"); v.remove("moving"); out.putAll(v); } // 진짜 차처럼 속도는 pollFast에서만

    CommandReply executeCommand(String cmd, String arg, Map<String, String> latest) {
        try (FileWriter w = new FileWriter("/data/local/tmp/fake.log", true)) { w.write(cmd + " " + arg + "\n"); } catch (Exception e) { return new CommandReply(false, "" + e); }
        Map<String, String> v = read();
        if ("1".equals(v.get("refuse"))) return new CommandReply(false, "DATC unavailable");
        if (cmd.startsWith("seat_") && cmd.endsWith("_set")) { // 차처럼 하나를 켜면 다른 하나는 꺼진다
            String who = cmd.contains("driver") ? "driver" : "passenger", kind = cmd.startsWith("seat_heat") ? "seat_heat." : "seat_vent.";
            v.put("seat_heat." + who, "0"); v.put("seat_vent." + who, "0"); v.put(kind + who, arg);
        }
        if (cmd.equals("wheel_heat_toggle")) v.put("wheel_heat", "1".equals(latest.get("wheel_heat")) ? "0" : "1"); // 진짜처럼 알려 준 값의 반대로
        if (cmd.startsWith("climate_driver_only_")) { boolean on = cmd.endsWith("_on"); v.put("climate.driver_only", on ? "1" : "0"); v.put("climate.passenger_temp", on ? "OFF" : "25"); }
        if (cmd.equals("climate_ac_toggle")) v.put("climate.ac", "1".equals(v.get("climate.ac")) ? "0" : "1");
        if (cmd.equals("climate_driver_temp_up")) v.put("climate.driver_temp", "" + (Float.parseFloat(v.get("climate.driver_temp")) + .5f));
        try (FileWriter w = new FileWriter(FILE)) { for (Map.Entry<String, String> e : v.entrySet()) w.write(e.getKey() + "=" + e.getValue() + "\n"); } catch (Exception e) { return new CommandReply(false, "" + e); }
        return new CommandReply(true, "ok");
    }

    private static Map<String, String> read() {
        Map<String, String> m = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(FILE))) {
            for (String l; (l = r.readLine()) != null; ) { int i = l.indexOf('='); if (i > 0) m.put(l.substring(0, i), l.substring(i + 1).trim()); }
        } catch (Exception e) { return new HashMap<>(); }
        return m;
    }
}
