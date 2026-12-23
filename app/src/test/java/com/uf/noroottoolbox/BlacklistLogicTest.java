package com.uf.noroottoolbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.LinkedHashSet;
import java.util.Set;

public class BlacklistLogicTest {

    @Test
    public void parseNullAndEmpty() {
        assertTrue(BlacklistLogic.parse(null).isEmpty());
        assertTrue(BlacklistLogic.parse("").isEmpty());
        assertTrue(BlacklistLogic.parse("null").isEmpty());
        assertTrue(BlacklistLogic.parse("  ").isEmpty());
    }

    @Test
    public void parseList() {
        Set<String> s = BlacklistLogic.parse("alarm_clock,bluetooth, wifi");
        assertEquals(3, s.size());
        assertTrue(s.contains("alarm_clock"));
        assertTrue(s.contains("wifi"));
    }

    @Test
    public void joinRoundTrip() {
        Set<String> s = new LinkedHashSet<>();
        s.add("zen");
        s.add("vpn");
        assertEquals("zen,vpn", BlacklistLogic.join(s));
        assertEquals(s, BlacklistLogic.parse(BlacklistLogic.join(s)));
        assertEquals("", BlacklistLogic.join(new LinkedHashSet<>()));
    }

    @Test
    public void toggledKeepsUnknownSlots() {
        Set<String> current = BlacklistLogic.parse("some_unknown_slot,bluetooth");
        Set<String> next = BlacklistLogic.toggled(current, "alarm_clock", true);
        assertTrue(next.contains("some_unknown_slot"));
        assertTrue(next.contains("alarm_clock"));
        assertFalse(current.contains("alarm_clock"));
        Set<String> removed = BlacklistLogic.toggled(next, "bluetooth", false);
        assertFalse(removed.contains("bluetooth"));
        assertTrue(removed.contains("some_unknown_slot"));
    }
}
