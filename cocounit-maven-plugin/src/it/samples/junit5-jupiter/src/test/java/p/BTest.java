package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class BTest {

    @Test
    void value() throws Exception {
        Files.readAllBytes(Paths.get("README.txt").toAbsolutePath());
        // A temporary file is gone in the next run, which must not matter.
        Path temp = Files.createTempFile("cocounit", ".txt");
        temp.toFile().deleteOnExit();
        Files.readAllBytes(temp);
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
