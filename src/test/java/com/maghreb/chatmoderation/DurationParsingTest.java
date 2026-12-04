package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.MuteManager;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class DurationParsingTest {

    @Test
    public void testParseSeconds() {
        assertEquals(10000, MuteManager.parseDuration("10s"));
        assertEquals(30000, MuteManager.parseDuration("30s"));
        assertEquals(1000, MuteManager.parseDuration("1s"));
    }

    @Test
    public void testParseMinutes() {
        assertEquals(60000, MuteManager.parseDuration("1m"));
        assertEquals(300000, MuteManager.parseDuration("5m"));
        assertEquals(600000, MuteManager.parseDuration("10m"));
    }

    @Test
    public void testParseHours() {
        assertEquals(3600000, MuteManager.parseDuration("1h"));
        assertEquals(7200000, MuteManager.parseDuration("2h"));
        assertEquals(21600000, MuteManager.parseDuration("6h"));
    }

    @Test
    public void testParseDays() {
        assertEquals(86400000, MuteManager.parseDuration("1d"));
        assertEquals(604800000, MuteManager.parseDuration("7d"));
    }

    @Test
    public void testParsePermanent() {
        assertEquals(-1, MuteManager.parseDuration("permanent"));
        assertEquals(-1, MuteManager.parseDuration("perm"));
        assertEquals(-1, MuteManager.parseDuration("-1"));
        assertEquals(-1, MuteManager.parseDuration("PERMANENT"));
        assertEquals(-1, MuteManager.parseDuration("  permanent  "));
    }

    @Test
    public void testParseCombined() {
        assertEquals(90000, MuteManager.parseDuration("1m30s"));
        assertEquals(3660000, MuteManager.parseDuration("1h1m"));
        assertEquals(90000000, MuteManager.parseDuration("1d1h"));
    }

    @Test
    public void testInvalidDuration() {
        assertThrows(IllegalArgumentException.class, () -> MuteManager.parseDuration(""));
        assertThrows(IllegalArgumentException.class, () -> MuteManager.parseDuration("invalid"));
        assertThrows(IllegalArgumentException.class, () -> MuteManager.parseDuration("5x"));
        assertThrows(IllegalArgumentException.class, () -> MuteManager.parseDuration("5"));
        assertThrows(IllegalArgumentException.class, () -> MuteManager.parseDuration("s"));
        assertThrows(IllegalArgumentException.class, () -> MuteManager.parseDuration("5m30"));
    }

    @Test
    public void testFormatDuration() {
        assertEquals("10s", MuteManager.formatDuration(10000));
        assertEquals("1m", MuteManager.formatDuration(60000));
        assertEquals("1h", MuteManager.formatDuration(3600000));
        assertEquals("1d", MuteManager.formatDuration(86400000));
        assertEquals("0s", MuteManager.formatDuration(0));
        assertEquals("0s", MuteManager.formatDuration(-1));
    }
}