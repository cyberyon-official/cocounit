package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

class BSecondTest {

    @Test
    void usesAClassAndATrackedFile() throws Exception {
        assertTrue(A.value() > 0);
        assertTrue(Files.readAllBytes(Paths.get("data.txt")).length > 0);
    }
}
