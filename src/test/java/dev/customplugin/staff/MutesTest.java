package dev.customplugin.staff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class MutesTest {

    @Test
    void readsDurations() {
        assertEquals(Duration.ofMinutes(10), Mutes.parse("10m"));
        assertEquals(Duration.ofHours(2), Mutes.parse("2h"));
        assertEquals(Duration.ofDays(1), Mutes.parse("1d"));
        for (String wrong : new String[] {"", "10", "m", "0m", "-5m", "10s", "10m5", "99999d"}) {
            assertNull(Mutes.parse(wrong), wrong);
        }
    }
}
