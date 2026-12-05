import java.sql.DriverManager;
import org.flywaydb.core.Flyway;

class TestMigrationBaseline {
    public static void main(String[] args) throws Exception {
        String url = System.getenv("NORTHLINE_TEST_URL");
        String password = System.getenv().getOrDefault("NORTHLINE_TEST_MYSQL_PASSWORD", "");
        if (url == null || !url.startsWith("jdbc:mysql://127.0.0.1:")
                || !url.contains("/northline_test_upgrade_")) {
            throw new IllegalArgumentException("Use a disposable upgrade test database.");
        }
        Flyway.configure().dataSource(url, args[0], password).target("15").load().migrate();
        try (var connection = DriverManager.getConnection(url, args[0], password);
             var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO organizations (name, slug) VALUES ('Upgrade Fixture', 'upgrade-fixture')");
        }
    }
}
