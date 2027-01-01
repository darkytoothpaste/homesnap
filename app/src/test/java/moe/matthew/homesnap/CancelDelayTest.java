package moe.matthew.homesnap;

import static org.junit.Assert.*;
import org.junit.Test;

public final class CancelDelayTest {
    @Test public void defaultPreservesOriginalTiming() {
        assertEquals(60, CancelDelay.DEFAULT_MS);
        assertTrue(CancelDelay.valid(CancelDelay.DEFAULT_MS));
    }

    @Test public void acceptsEveryMillisecondIncludingZero() {
        for (int value = 0; value <= 60; value++) {
            assertTrue(CancelDelay.valid(value));
            assertEquals(value, CancelDelay.parse(Integer.toString(value)));
        }
    }

    @Test public void rejectsOutOfRangeOrNonIntegerInput() {
        for (int bad : new int[]{Integer.MIN_VALUE, -1, 61, Integer.MAX_VALUE}) {
            assertFalse(CancelDelay.valid(bad));
        }
        for (String invalid : new String[]{null, "", " ", "61", "-1", "+5", "10.5", "15ms", "9999999999"}) {
            assertEquals(CancelDelay.UNKNOWN, CancelDelay.parse(invalid));
        }
    }
}
