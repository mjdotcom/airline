package airline.dao;

import airline.Db;
import airline.Session;
import airline.security.Guard;

import java.sql.*;
import java.util.*;

/** Writes security_log (append-only) and lets admins read audit_log / security_log. */
public final class LogDAO {
    private LogDAO() {}

    public static void event(String type, String detail) {
        event(type, Session.isLoggedIn() ? Session.user().userId() : null,
                Session.isLoggedIn() ? Session.user().username() : null, detail);
    }

    public static void event(String type, Integer userId, String username, String detail) {
        try (Connection c = Db.get();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO security_log (event_type, user_id, username, detail, session_ref) VALUES (?,?,?,?,?)")) {
            ps.setString(1, type);
            if (userId == null) ps.setNull(2, Types.INTEGER); else ps.setInt(2, userId);
            ps.setString(3, username == null ? null : trunc(username, 40));
            ps.setString(4, detail == null ? null : trunc(detail, 200));
            ps.setString(5, Session.ref());
            ps.executeUpdate();
        } catch (Exception e) {
            System.err.println("Could not write security_log: " + e.getMessage());
        }
    }

    private static String trunc(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    public static List<Object[]> audit(int limit) throws SQLException {
        Guard.require(Session.isAdmin(), "view the audit log");
        return rows("SELECT audit_id, event_time, table_name, operation, record_key, app_user_id, db_user, " +
                "COALESCE(old_values,''), COALESCE(new_values,'') FROM audit_log ORDER BY audit_id DESC LIMIT ?", limit, 9);
    }

    public static List<Object[]> security(int limit) throws SQLException {
        Guard.require(Session.isAdmin(), "view the security log");
        return rows("SELECT log_id, event_time, event_type, user_id, username, detail, session_ref " +
                "FROM security_log ORDER BY log_id DESC LIMIT ?", limit, 7);
    }

    private static List<Object[]> rows(String sql, int limit, int cols) throws SQLException {
        List<Object[]> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Object[] r = new Object[cols];
                    for (int i = 0; i < cols; i++) r[i] = rs.getObject(i + 1);
                    out.add(r);
                }
            }
        }
        return out;
    }
}
