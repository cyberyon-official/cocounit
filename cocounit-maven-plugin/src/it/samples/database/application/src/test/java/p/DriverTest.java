package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class DriverTest {

    @Test
    void projectGetsItsOwnDriver() throws Exception {
        assertEquals(1, Collections.list(DriverManager.getDrivers()).size());
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            assertEquals("3.41.2", connection.getMetaData().getDatabaseProductVersion());
        }
    }
}
