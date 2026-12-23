package com.uf.noroottoolbox;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MonitorLogicTest {
    @Test
    public void freq() {
        assertEquals("2265 MHz", MonitorLogic.formatFreqKhz(2265600));
        assertEquals("--", MonitorLogic.formatFreqKhz(-1));
    }

    @Test
    public void temp() {
        assertEquals("42.5°C", MonitorLogic.formatTempMilliC(42500));
        assertEquals("36.0°C", MonitorLogic.formatTempMilliC(360));
        assertEquals("--", MonitorLogic.formatTempMilliC(0));
    }

    @Test
    public void misc() {
        assertEquals("12.0 GB", MonitorLogic.formatBytes(12L * 1024 * 1024 * 1024));
        assertEquals("850 mA", MonitorLogic.formatCurrentMicroA(-850000));
        assertEquals(123L, MonitorLogic.parseLong(" 123\n"));
        assertEquals(-1L, MonitorLogic.parseLong("abc"));
        assertEquals("2 小时 5 分", MonitorLogic.formatUptime(2 * 3600_000L + 5 * 60_000L));
    }
}
