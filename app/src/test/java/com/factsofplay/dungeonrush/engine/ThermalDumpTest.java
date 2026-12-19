package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

/** `dumpsys thermalservice` as AOSP ThermalManagerService.dumpInternal (main) writes it. */
public class ThermalDumpTest {
    static String t(float v, int type, String name) {
        return "\tTemperature{mValue=" + v + ", mType=" + type + ", mName=" + name + ", mStatus=0}\n";
    }

    static final String DUMP = "IsStatusOverride: false\n"
            + "ThermalEventListeners:\n"
            + "\tcallbacks: 1\n"
            + "ThermalStatusListeners:\n"
            + "\tcallbacks: 2\n"
            + "Thermal Status: 0\n"
            + "Cached temperatures:\n"
            + t(37.5f, 2, "battery") + t(40.0f, 3, "skin")
            + "HAL Ready: true\n"
            + "HAL connection:\n"
            + "\tThermalHAL AIDL 1  connected: yes\n"
            + "Current temperatures from HAL:\n"
            + t(48.25f, 0, "cpu0") + t(52.1f, 0, "cpu7") + t(50.0f, 0, "cpu4")
            + t(48.0f, 1, "gpu") + t(38.2f, 3, "skin") + t(36.5f, 2, "battery")
            + t(3800f, 6, "vbat") + t(Float.NaN, 13, "soc") + t(41.0f, -1, "other")
            + "Current cooling devices from HAL:\n"
            + "\tCoolingDevice{mValue=0, mType=2, mName=cpu0}\n"
            + "Temperature static thresholds from HAL:\n"
            + "\tTemperatureThreshold{mType=0, mName=cpu0, mHotThrottlingThresholds=[NaN, 80.0], mColdThrottlingThresholds=[NaN]}\n"
            + "Temperature headroom thresholds:\n"
            + "[NaN, 0.7, 0.85, 1.0, NaN, NaN, NaN]\n";

    @Test
    public void theHighestOfEachTypeFromTheHal() {
        assertEquals("CPU 52.1 °C (highest of 3), GPU 48.0 °C, skin 38.2 °C, battery 36.5 °C", ThermalDump.temperatures(DUMP));
    }

    /** Before the HAL is ready the dump has only the cached ones. */
    @Test
    public void theCachedOnesWithoutTheHal() {
        String dump = "Thermal Status: 0\nCached temperatures:\n" + t(37.5f, 2, "battery") + t(40.0f, 3, "skin") + "HAL Ready: false\n";
        assertEquals("skin 40.0 °C, battery 37.5 °C", ThermalDump.temperatures(dump));
    }

    @Test
    public void saysWhyThereAreNone() {
        assertNull(ThermalDump.temperatures(null));
        assertEquals("dumpsys thermalservice wrote nothing", ThermalDump.whyNone(""));
        String denied = "Permission Denial: can't dump ThermalManagerService from from pid=1, uid=2 due to missing android.permission.DUMP permission\n";
        assertNull(ThermalDump.temperatures(denied));
        assertEquals("the dump was refused (no DUMP permission)", ThermalDump.whyNone(denied));
        String notReady = "Thermal Status: 0\nCached temperatures:\nHAL Ready: false\n";
        assertNull(ThermalDump.temperatures(notReady));
        assertEquals("the thermal HAL is not ready", ThermalDump.whyNone(notReady));
        assertEquals("no HAL temperatures in the dump", ThermalDump.whyNone("Thermal Status: 0\n"));
    }

    @Test
    public void headroomThresholdsByStatus() {
        Map<Integer, Float> m = new HashMap<>();
        m.put(3, 1.0f);
        m.put(1, 0.7f);
        m.put(2, 0.85f);
        m.put(9, 2f);
        assertEquals("light 0.70, moderate 0.85, severe 1.00, status 9 2.00", ThermalDump.thresholds(m));
        assertEquals("none", ThermalDump.thresholds(new HashMap<>()));
        assertEquals("none", ThermalDump.thresholds(null));
    }
}
