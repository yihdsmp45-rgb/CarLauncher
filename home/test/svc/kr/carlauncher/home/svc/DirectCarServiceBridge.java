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

    void initDriveFuel(java.io.File dir) { }
    void flushDriveFuel() { }
    void pollDriveFuelBackground() { }
    void pollFast(Map<String, String> out) { out.putAll(read()); }
    void pollExtended(Map<String, String> out) { out.putAll(read()); }

    CommandReply executeCommand(String cmd, String arg, Map<String, String> latest) {
        try (FileWriter w = new FileWriter("/data/local/tmp/fake.log", true)) { w.write(cmd + "\n"); } catch (Exception e) { return new CommandReply(false, "" + e); }
        Map<String, String> v = read();
        if ("1".equals(v.get("refuse"))) return new CommandReply(false, "DATC unavailable");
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
