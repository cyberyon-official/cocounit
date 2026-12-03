package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class BTest {

    @Test
    void value() throws Exception {
        java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("README.txt"));
        assertEquals(2, B.value());
    }

    @Nested
    class Twice {
        @Test
        void value() {
            assertEquals(4, B.value() * 2);
        }
    }
}
