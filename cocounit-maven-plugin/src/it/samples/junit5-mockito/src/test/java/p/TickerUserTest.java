package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class TickerUserTest {
    // Runs after RetransformTest (alphabetical order); Ticker is only
    // recorded by its own probes (no constructor, no class literal).
    @Test
    public void usesTicker() {
        assertEquals(7, Ticker.tick());
    }
}
