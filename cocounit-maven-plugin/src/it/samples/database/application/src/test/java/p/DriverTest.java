package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class DriverTest {

    @Test
    void projectGetsItsOwnDriver() throws Exception {
        assertEquals(1, Collections.list(DriverManager.getDrivers()).size());
        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:")) {
            String version = connection.getMetaData().getDatabaseProductVersion();
            assertTrue(version.startsWith("2.1.214 "), version);
        }
    }
}
