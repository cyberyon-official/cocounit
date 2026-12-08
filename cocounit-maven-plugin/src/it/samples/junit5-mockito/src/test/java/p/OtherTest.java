package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class OtherTest {
    @Test
    public void usesOther() {
        assertEquals(1, new Other().value());
    }
}
