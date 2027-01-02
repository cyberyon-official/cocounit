package p;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Properties;

/**
 * Cocounit's database, which Maven's JVM serves at the address of its lock file.
 */
public final class Database {

    private static Connection holder;

    private Database() {
    }

    /** Locks the row every save of the test class writes, until {@link #release}. */
    public static void holdBack(String testClass) throws Exception {
        holder = connect();
        holder.setAutoCommit(false);
        try (PreparedStatement merge = holder.prepareStatement("MERGE INTO Test(className, methodName, failing)"
                + " KEY(className, methodName) VALUES (?, '', 0)")) {
            merge.setString(1, testClass);
            merge.executeUpdate();
        }
    }

    public static void release() throws Exception {
        holder.rollback();
        holder.close();
    }

    /** Refuses every later save of the test class, with an error Cocounit does not retry. */
    public static void refuse(String testClass) throws Exception {
        try (Connection connection = connect()) {
            connection.createStatement().execute("ALTER TABLE Test ADD CONSTRAINT Refused CHECK (className <> '"
                    + testClass + "') NOCHECK");
        }
    }

    public static int countDependencies(String testClass) throws Exception {
        try (Connection connection = connect();
                PreparedStatement select = connection.prepareStatement("SELECT COUNT(*) FROM Test"
                        + " JOIN Dependency ON Dependency.testId = Test.id WHERE className = ?")) {
            select.setString(1, testClass);
            try (ResultSet result = select.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private static Connection connect() throws Exception {
        Properties lock = new Properties();
        try (InputStream file = Files.newInputStream(Paths.get("cocounit.lock.db"))) {
            lock.load(file);
        }
        return DriverManager.getConnection(
                "jdbc:h2:tcp://" + lock.getProperty("server") + "/" + lock.getProperty("id"));
    }
}
