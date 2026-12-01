package airline;

import java.sql.*;

/** Opens JDBC connections as the least-privilege account (never root). Credentials come from env vars. */
public final class Db {
    private Db() {}

    private static String env(String k, String def) {
        String v = System.getenv(k);
        return (v == null || v.isBlank()) ? def : v;
    }

    /**
     * Fresh connection per unit of work (no pooling), so @app_user_id can never leak from one
     * staff member to another. The audit triggers read this session variable.
     */
    public static Connection get() throws SQLException {
        String pw = System.getenv("AIRLINE_DB_PASSWORD");
        if (pw == null) throw new SQLException("Set the AIRLINE_DB_PASSWORD environment variable.");
        String url = env("AIRLINE_DB_URL", "jdbc:mysql://localhost:3306/airline_ticketing");
        Connection c = DriverManager.getConnection(url, env("AIRLINE_DB_USER", "airline_app"), pw);
        try (PreparedStatement ps = c.prepareStatement("SET @app_user_id = ?")) {
            ps.setInt(1, Session.isLoggedIn() ? Session.user().userId() : 0);
            ps.execute();
        }
        return c;
    }

    @FunctionalInterface public interface Work<T> { T run(Connection c) throws Exception; }

    /** Runs work in one transaction: commit on success, rollback on any exception. */
    public static <T> T tx(Work<T> w) throws Exception {
        try (Connection c = get()) {
            c.setAutoCommit(false);
            try {
                T r = w.run(c);
                c.commit();
                return r;
            } catch (Exception e) {
                c.rollback();
                throw e;
            }
        }
    }

    public static boolean isDuplicate(SQLException e) { return e.getErrorCode() == 1062; }
    public static boolean isFkViolation(SQLException e) { return e.getErrorCode() == 1451 || e.getErrorCode() == 1452; }
}
