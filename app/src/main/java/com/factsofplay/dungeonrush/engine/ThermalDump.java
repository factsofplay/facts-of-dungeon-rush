package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The temperatures of `dumpsys thermalservice`, for the log's "Text reader" line: the battery's alone did not say
 * whether the CPU heated (issue #23). The app may run it only when the DUMP permission was granted over adb.
 *
 * The dump (AOSP ThermalManagerService.dumpInternal, main) has the lines "Cached temperatures:" and, once the HAL is
 * ready, "Current temperatures from HAL:", each followed by one tab-indented line per sensor in the form of
 * android.os.Temperature.toString(): "Temperature{mValue=45.2, mType=0, mName=cpu0, mStatus=0}". The types are those
 * of android.hardware.thermal TemperatureType.aidl: CPU 0, GPU 1, BATTERY 2, SKIN 3 ... POGO 19; BCL_VOLTAGE,
 * BCL_CURRENT and BCL_PERCENTAGE (6 to 8) are no temperatures and are left out.
 */
public final class ThermalDump {
    private ThermalDump() {
    }

    /** Type number (TemperatureType.aidl) to its name in the log; null: not a temperature. */
    static final String[] NAMES = {"CPU", "GPU", "battery", "skin", "USB port", "power amplifier", null, null, null, "NPU", "TPU",
            "display", "modem", "SoC", "Wi-Fi", "camera", "flashlight", "speaker", "ambient", "pogo"};
    /** The order in the log: what heats under load first. */
    static final int[] ORDER = {0, 1, 13, 9, 10, 3, 2, 11, 12, 14, 15, 16, 17, 4, 5, 18, 19};

    private static final Pattern TEMPERATURE = Pattern.compile("Temperature\\{mValue=([^,]+), mType=(-?\\d+), mName=");
    static final String HAL = "Current temperatures from HAL:", CACHED = "Cached temperatures:";

    /**
     * "CPU 52.1 °C (highest of 8), GPU 48.0 °C, skin 38.2 °C, battery 36.5 °C": the highest of each type, from the
     * HAL's current temperatures (the cached ones when the dump has none); null when the dump has no temperature.
     */
    public static String temperatures(String dump) {
        if (dump == null) return null;
        Map<Integer, float[]> byType = read(dump, HAL);
        if (byType.isEmpty()) byType = read(dump, CACHED);
        if (byType.isEmpty()) return null;
        List<String> out = new ArrayList<>();
        for (int type : ORDER) {
            float[] v = byType.get(type);
            if (v == null) continue;
            out.add(String.format(Locale.US, "%s %.1f °C", NAMES[type], v[0]) + (v[1] > 1 ? " (highest of " + (int) v[1] + ")" : ""));
        }
        return String.join(", ", out);
    }

    /** Why temperatures() found none, for the log. */
    public static String whyNone(String dump) {
        if (dump == null || dump.trim().isEmpty()) return "dumpsys thermalservice wrote nothing";
        if (dump.contains("Permission Denial")) return "the dump was refused (no DUMP permission)";
        if (dump.contains("HAL Ready: false")) return "the thermal HAL is not ready";
        return "no HAL temperatures in the dump";
    }

    /** Per type: {highest value, sensors}, from the tab-indented lines under the header. */
    private static Map<Integer, float[]> read(String dump, String header) {
        Map<Integer, float[]> out = new TreeMap<>();
        boolean in = false;
        for (String line : dump.split("\n")) {
            if (!in) {
                in = line.trim().equals(header);
                continue;
            }
            if (!line.startsWith("\t")) break;
            Matcher m = TEMPERATURE.matcher(line);
            if (!m.find()) continue;
            int type = Integer.parseInt(m.group(2));
            if (type < 0 || type >= NAMES.length || NAMES[type] == null) continue;
            float value;
            try {
                value = Float.parseFloat(m.group(1));
            } catch (NumberFormatException e) {
                continue;
            }
            if (Float.isNaN(value)) continue;
            float[] v = out.get(type);
            if (v == null) out.put(type, new float[]{value, 1});
            else {
                v[0] = Math.max(v[0], value);
                v[1]++;
            }
        }
        return out;
    }

    /** PowerManager.THERMAL_STATUS_*: 1 light ... 6 shutdown. */
    static final String[] STATUS = {"none", "light", "moderate", "severe", "critical", "emergency", "shutdown"};

    /**
     * PowerManager.getThermalHeadroomThresholds() for the log: "light 0.70, moderate 0.85, severe 1.00" (the headroom at
     * which each thermal status begins); "none" for an empty map.
     */
    public static String thresholds(Map<Integer, Float> m) {
        if (m == null || m.isEmpty()) return "none";
        List<String> out = new ArrayList<>();
        for (Map.Entry<Integer, Float> e : new TreeMap<>(m).entrySet()) {
            int s = e.getKey();
            String name = s >= 0 && s < STATUS.length ? STATUS[s] : "status " + s;
            out.add(String.format(Locale.US, "%s %.2f", name, e.getValue()));
        }
        return String.join(", ", out);
    }
}
