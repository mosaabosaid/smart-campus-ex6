package il.ac.braude.parking.server;

/**
 * Centralized MySQL configuration (Server module only).
 * Update DEFAULT_PASSWORD if your local MySQL root password is different,
 * or set environment variables: DB_URL, DB_USER, DB_PASSWORD.
 */
public final class DatabaseConfig {

    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/smart_campus_parking?serverTimezone=Asia/Jerusalem&useSSL=false&allowPublicKeyRetrieval=true";
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASSWORD = "MOSA_yasmin03";

    private DatabaseConfig() {
    }

    public static String getUrl() {
        return System.getenv().getOrDefault("DB_URL", DEFAULT_URL);
    }

    public static String getUser() {
        return System.getenv().getOrDefault("DB_USER", DEFAULT_USER);
    }

    public static String getPassword() {
        return System.getenv().getOrDefault("DB_PASSWORD", DEFAULT_PASSWORD);
    }
}
