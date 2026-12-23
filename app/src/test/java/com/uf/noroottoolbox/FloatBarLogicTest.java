package com.uf.noroottoolbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;

public class FloatBarLogicTest {

    @Test
    public void styles() {
        assertTrue(FloatBarLogic.isDarkStyle(FloatBarLogic.STYLE_DARK_CAPSULE));
        assertTrue(FloatBarLogic.isDarkStyle(FloatBarLogic.STYLE_SOLID_BLACK));
        assertFalse(FloatBarLogic.isDarkStyle(FloatBarLogic.STYLE_LIGHT_CAPSULE));
        assertTrue(FloatBarLogic.isCapsule(FloatBarLogic.STYLE_LIGHT_CAPSULE));
        assertFalse(FloatBarLogic.isCapsule(FloatBarLogic.STYLE_SOLID_WHITE));
        assertEquals(80, FloatBarLogic.clampScale(10));
        assertEquals(120, FloatBarLogic.clampScale(999));
        assertEquals(100, FloatBarLogic.clampScale(100));
    }

    @Test
    public void clockFormat() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 2);
        cal.set(Calendar.MINUTE, 5);
        cal.set(Calendar.SECOND, 9);
        assertEquals("02:05", FloatBarLogic.formatClock(cal, true, false));
        assertEquals("02:05:09", FloatBarLogic.formatClock(cal, true, true));
        assertEquals("2:05", FloatBarLogic.formatClock(cal, false, false));
        cal.set(Calendar.HOUR_OF_DAY, 0);
        assertEquals("12:05", FloatBarLogic.formatClock(cal, false, false));
        cal.set(Calendar.HOUR_OF_DAY, 13);
        assertEquals("1:05", FloatBarLogic.formatClock(cal, false, false));
    }

    @Test
    public void mergedBlacklist() {
        String merged = FloatBarLogic.mergedBlacklist("zen,custom_slot");
        for (String slot : FloatBarLogic.ALL_ICON_SLOTS) {
            assertTrue(merged.contains(slot));
        }
        assertTrue(merged.contains("custom_slot")); // 未知槽位保留
        assertEquals(merged, FloatBarLogic.mergedBlacklist(merged)); // 幂等
        assertTrue(FloatBarLogic.mergedBlacklist(null).contains("wifi"));
        assertTrue(FloatBarLogic.mergedBlacklist("").contains("bluetooth"));
    }

    @Test
    public void batteryAndSignal() {
        assertEquals(63, FloatBarLogic.batteryPercent(63, 100));
        assertEquals(50, FloatBarLogic.batteryPercent(1, 2));
        assertEquals(-1, FloatBarLogic.batteryPercent(-1, 100));
        assertEquals(-1, FloatBarLogic.batteryPercent(50, 0));
        assertEquals(4, FloatBarLogic.signalBarsFromDbm(-70));
        assertEquals(2, FloatBarLogic.signalBarsFromDbm(-100));
        assertEquals(0, FloatBarLogic.signalBarsFromDbm(-120));
        assertEquals(-1, FloatBarLogic.signalBarsFromDbm(0));
        assertEquals(3, FloatBarLogic.wifiArcsFromRssi(-40));
        assertEquals(1, FloatBarLogic.wifiArcsFromRssi(-80));
        assertEquals(-1, FloatBarLogic.wifiArcsFromRssi(0));
    }
}
