package com.uf.noroottoolbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RedOneLogicTest {
    @Test
    public void disableTargetsClassicClockOnly() {
        assertEquals("pm disable-user --user 0 com.oplus.keyguard.clock.base 2>&1",
                RedOneLogic.disableCommand());
    }

    @Test
    public void restoreReenablesClassicClock() {
        assertTrue(RedOneLogic.restoreCommand()
                .contains("pm enable --user 0 com.oplus.keyguard.clock.base"));
    }

    @Test
    public void disabledDetection() {
        assertTrue(RedOneLogic.isClassicClockDisabled(
                "package:com.oplus.keyguard.clock.base"));
        assertFalse(RedOneLogic.isClassicClockDisabled(""));
        assertFalse(RedOneLogic.isClassicClockDisabled(null));
    }
}
