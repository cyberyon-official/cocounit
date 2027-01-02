package p;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

class CThirdTest {

    @Test
    void rewritesBothFilesThenReleasesTheSave() throws Exception {
        Files.write(Paths.get("target/classes/p/A.class"), Files.readAllBytes(Paths.get("target/classes/p/B.class")));
        Files.write(Paths.get("data.txt"), "rewritten".getBytes(StandardCharsets.UTF_8));
        Database.release();
    }
}
