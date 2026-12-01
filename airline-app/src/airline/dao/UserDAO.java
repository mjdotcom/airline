package airline.dao;

import airline.Db;
import airline.Session;
import airline.model.Models.AppUser;
import airline.security.Crypto;
import airline.security.Guard;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/** Staff accounts: login with lockout, account management (admin only). No DELETE - accounts are deactivated. */
public final class UserDAO {
    private UserDAO() {}
    public static final List<String> ROLES = List.of("ADMIN", "SALES", "AGENT");
    private static final int MAX_ATTEMPTS = 5, LOCK_MINUTES = 15;
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_.]{3,40}$");
    private static final String DUMMY_HASH = Crypto.hashPassword("dummy-password".toCharArray()); // equalises timing

    private static AppUser map(ResultSet rs) throws SQLException {
        java.sql.Date exp = rs.getDate("account_expires");
        return new AppUser(rs.getInt("user_id"), rs.getString("username"), rs.getString("role"),
                rs.getBoolean("active"), exp == null ? null : exp.toLocalDate());
    }

    /** Verifies credentials. Always the same error text so attackers cannot tell which part was wrong. */
    public static AppUser authenticate(String username, char[] password) throws SQLException {
        final String generic = "Invalid username or password.";
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT user_id, username, password_hash, role, active, account_expires, failed_attempts, " +
                            "(locked_until IS NOT NULL AND locked_until > NOW()) AS is_locked, " +
                            "(account_expires IS NOT NULL AND account_expires < CURDATE()) AS is_expired " +
                            "FROM app_user WHERE username = ?")) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        Crypto.verifyPassword(password, DUMMY_HASH);
                        LogDAO.event("LOGIN_FAILED", null, username, "unknown username");
                        throw new IllegalArgumentException(generic);
                    }
                    int id = rs.getInt("user_id");
                    if (rs.getBoolean("is_locked")) {
                        LogDAO.event("LOGIN_BLOCKED", id, username, "account locked");
                        throw new IllegalArgumentException("Account temporarily locked. Try again in " + LOCK_MINUTES + " minutes.");
                    }
                    boolean ok = Crypto.verifyPassword(password, rs.getString("password_hash"));
                    if (ok && (!rs.getBoolean("active") || rs.getBoolean("is_expired"))) {
                        LogDAO.event("LOGIN_FAILED", id, username, rs.getBoolean("active") ? "account expired" : "account inactive");
                        throw new IllegalArgumentException(generic);
                    }
                    if (ok) {
                        try (PreparedStatement up = c.prepareStatement(
                                "UPDATE app_user SET failed_attempts = 0, locked_until = NULL, last_login = NOW() WHERE user_id = ?")) {
                            up.setInt(1, id);
                            up.executeUpdate();
                        }
                        AppUser u = map(rs);
                        LogDAO.event("LOGIN_OK", id, username, null);
                        return u;
                    }
                    int attempts = rs.getInt("failed_attempts") + 1;
                    boolean lock = attempts >= MAX_ATTEMPTS;
                    try (PreparedStatement up = c.prepareStatement(
                            "UPDATE app_user SET failed_attempts = ?, locked_until = " +
                                    (lock ? "NOW() + INTERVAL " + LOCK_MINUTES + " MINUTE" : "locked_until") + " WHERE user_id = ?")) {
                        up.setInt(1, lock ? 0 : attempts);
                        up.setInt(2, id);
                        up.executeUpdate();
                    }
                    LogDAO.event(lock ? "ACCOUNT_LOCKED" : "LOGIN_FAILED", id, username, "bad password (" + attempts + ")");
                    throw new IllegalArgumentException(generic);
                }
            }
        }
    }

    public static List<AppUser> findAll() throws SQLException {
        Guard.require(Session.isAdmin(), "view staff accounts");
        List<AppUser> out = new ArrayList<>();
        try (Connection c = Db.get(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT user_id, username, role, active, account_expires FROM app_user ORDER BY username")) {
            while (rs.next()) out.add(map(rs));
        }
        return out;
    }

    public static int create(String username, char[] pw, String role, LocalDate expires) throws SQLException {
        Guard.require(Session.isAdmin(), "create a staff account");
        if (username == null || !USERNAME.matcher(username).matches())
            throw new IllegalArgumentException("Username: 3-40 letters, digits, '_' or '.'.");
        if (!ROLES.contains(role)) throw new IllegalArgumentException("Invalid role.");
        String err = Crypto.checkPolicy(pw);
        if (err != null) throw new IllegalArgumentException(err);
        return insert(username, pw, role, expires);
    }

    /** Used by Bootstrap (no signed-in admin yet) - not reachable from the UI. */
    public static int insert(String username, char[] pw, String role, LocalDate expires) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO app_user (username, password_hash, role, account_expires) VALUES (?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, Crypto.hashPassword(pw));
            ps.setString(3, role);
            if (expires == null) ps.setNull(4, Types.DATE); else ps.setDate(4, java.sql.Date.valueOf(expires));
            ps.executeUpdate();
            try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getInt(1); }
        } catch (SQLException e) {
            if (Db.isDuplicate(e)) throw new IllegalArgumentException("That username is already taken.");
            throw e;
        }
    }

    public static void setActive(int userId, boolean active) throws SQLException {
        Guard.require(Session.isAdmin(), "change a staff account");
        if (userId == Session.user().userId()) throw new IllegalArgumentException("You cannot deactivate your own account.");
        exec("UPDATE app_user SET active = ? WHERE user_id = ?", active ? 1 : 0, userId);
    }

    public static void setRole(int userId, String role) throws SQLException {
        Guard.require(Session.isAdmin(), "change a staff role");
        if (userId == Session.user().userId()) throw new IllegalArgumentException("You cannot change your own role.");
        if (!ROLES.contains(role)) throw new IllegalArgumentException("Invalid role.");
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE app_user SET role = ? WHERE user_id = ?")) {
            ps.setString(1, role);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    public static void setExpiry(int userId, LocalDate expires) throws SQLException {
        Guard.require(Session.isAdmin(), "change a staff account");
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE app_user SET account_expires = ? WHERE user_id = ?")) {
            if (expires == null) ps.setNull(1, Types.DATE); else ps.setDate(1, java.sql.Date.valueOf(expires));
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    public static void unlock(int userId) throws SQLException {
        Guard.require(Session.isAdmin(), "unlock a staff account");
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE app_user SET failed_attempts = 0, locked_until = NULL WHERE user_id = ?")) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
        LogDAO.event("ACCOUNT_UNLOCKED", "user_id=" + userId);
    }

    public static void resetPassword(int userId, char[] pw) throws SQLException {
        Guard.require(Session.isAdmin(), "reset a password");
        String err = Crypto.checkPolicy(pw);
        if (err != null) throw new IllegalArgumentException(err);
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE app_user SET password_hash = ? WHERE user_id = ?")) {
            ps.setString(1, Crypto.hashPassword(pw));
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
        LogDAO.event("PASSWORD_RESET", "user_id=" + userId);
    }

    public static void changeOwnPassword(char[] oldPw, char[] newPw) throws SQLException {
        Guard.require(Session.isLoggedIn(), "change your password");
        String err = Crypto.checkPolicy(newPw);
        if (err != null) throw new IllegalArgumentException(err);
        int id = Session.user().userId();
        try (Connection c = Db.get()) {
            String stored;
            try (PreparedStatement ps = c.prepareStatement("SELECT password_hash FROM app_user WHERE user_id = ?")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); stored = rs.getString(1); }
            }
            if (!Crypto.verifyPassword(oldPw, stored)) throw new IllegalArgumentException("Current password is incorrect.");
            try (PreparedStatement ps = c.prepareStatement("UPDATE app_user SET password_hash = ? WHERE user_id = ?")) {
                ps.setString(1, Crypto.hashPassword(newPw));
                ps.setInt(2, id);
                ps.executeUpdate();
            }
        }
        LogDAO.event("PASSWORD_CHANGED", null);
    }

    private static void exec(String sql, int a, int b) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, a);
            ps.setInt(2, b);
            ps.executeUpdate();
        }
    }
}
