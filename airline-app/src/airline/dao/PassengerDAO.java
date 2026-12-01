package airline.dao;

import airline.Db;
import airline.Session;
import airline.model.Models.Passenger;
import airline.security.Crypto;
import airline.security.Guard;
import airline.security.Mask;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

public final class PassengerDAO {
    private PassengerDAO() {}
    private static final String COLS =
            "passenger_id, last_name, contact_number, email, date_of_birth, passport_number, status";
    private static final Pattern NAME = Pattern.compile("^[\\p{L}][\\p{L} .'-]{0,49}$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 -]{7,15}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PASSPORT = Pattern.compile("^[A-Z0-9]{6,12}$");

    /** Throws IllegalArgumentException with a user-friendly message. */
    public static void validate(Passenger p) {
        if (p.lastName() == null || !NAME.matcher(p.lastName().trim()).matches())
            throw new IllegalArgumentException("Last name: letters only (max 50 characters).");
        if (p.contactNumber() == null || !PHONE.matcher(p.contactNumber().trim()).matches())
            throw new IllegalArgumentException("Contact number: 7-15 digits (may start with +).");
        if (p.email() == null || p.email().length() > 100 || !EMAIL.matcher(p.email().trim()).matches())
            throw new IllegalArgumentException("Email address is not valid.");
        if (p.dateOfBirth() == null || p.dateOfBirth().isAfter(LocalDate.now()) || p.dateOfBirth().getYear() < 1900)
            throw new IllegalArgumentException("Date of birth must be a past date (yyyy-mm-dd).");
        if (p.passportNumber() == null || !PASSPORT.matcher(p.passportNumber().trim().toUpperCase()).matches())
            throw new IllegalArgumentException("Passport number: 6-12 letters/digits.");
        if (!List.of("ACTIVE", "INACTIVE").contains(p.status()))
            throw new IllegalArgumentException("Status must be ACTIVE or INACTIVE.");
    }

    private static Passenger map(ResultSet rs) throws SQLException {
        String contact = Crypto.decrypt(rs.getString("contact_number"));
        String email = Crypto.decrypt(rs.getString("email"));
        LocalDate dob = LocalDate.parse(Crypto.decrypt(rs.getString("date_of_birth")));
        String passport = Crypto.decrypt(rs.getString("passport_number"));
        if (!Session.canSeePII()) {           // masking for roles without PII access
            contact = Mask.tail(contact, 3);
            email = Mask.email(email);
            passport = Mask.tail(passport, 3);
            dob = null;
        }
        return new Passenger(rs.getInt("passenger_id"), rs.getString("last_name"), contact, email, dob,
                passport, rs.getString("status"));
    }

    public static int create(Passenger p) throws SQLException {
        Guard.require(Session.canWriteCore(), "add a passenger");
        validate(p);
        String passport = p.passportNumber().trim().toUpperCase();
        try (Connection c = Db.get();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO passenger (last_name, contact_number, email, date_of_birth, passport_number, " +
                             "passport_idx, dob_idx, status) VALUES (?,?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, p, passport);
            ps.executeUpdate();
            try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getInt(1); }
        } catch (SQLException e) {
            if (Db.isDuplicate(e)) throw new IllegalArgumentException("A passenger with this passport number already exists.");
            throw e;
        }
    }

    private static void bind(PreparedStatement ps, Passenger p, String passport) throws SQLException {
        ps.setString(1, p.lastName().trim());
        ps.setString(2, Crypto.encrypt(p.contactNumber().trim()));
        ps.setString(3, Crypto.encrypt(p.email().trim()));
        ps.setString(4, Crypto.encrypt(p.dateOfBirth().toString()));
        ps.setString(5, Crypto.encrypt(passport));
        ps.setString(6, Crypto.blindIndex(passport));
        ps.setString(7, Crypto.blindIndex(p.dateOfBirth().toString()));
        ps.setString(8, p.status());
    }

    public static boolean update(Passenger p) throws SQLException {
        Guard.require(Session.canWriteCore(), "update a passenger");
        validate(p);
        String passport = p.passportNumber().trim().toUpperCase();
        try (Connection c = Db.get();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE passenger SET last_name=?, contact_number=?, email=?, date_of_birth=?, passport_number=?, " +
                             "passport_idx=?, dob_idx=?, status=? WHERE passenger_id=?")) {
            bind(ps, p, passport);
            ps.setInt(9, p.passengerId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (Db.isDuplicate(e)) throw new IllegalArgumentException("Another passenger already has this passport number.");
            throw e;
        }
    }

    public static boolean delete(int id) throws SQLException {
        Guard.require(Session.canDelete(), "delete a passenger");
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM passenger WHERE passenger_id=?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (Db.isFkViolation(e))
                throw new IllegalArgumentException("This passenger has bookings and cannot be deleted.\nSet the status to INACTIVE instead.");
            throw e;
        }
    }

    public static Passenger findById(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT " + COLS + " FROM passenger WHERE passenger_id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
        }
    }

    public static List<Passenger> findAll() throws SQLException { return findByDobAndStatus(null, null); }

    /** The date is matched through the HMAC blind index; null arguments are ignored. */
    public static List<Passenger> findByDobAndStatus(LocalDate dob, String status) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT " + COLS + " FROM passenger WHERE 1=1");
        if (dob != null) sql.append(" AND dob_idx = ?");
        if (status != null && !status.isBlank()) sql.append(" AND status = ?");
        sql.append(" ORDER BY last_name, passenger_id");
        List<Passenger> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int i = 1;
            if (dob != null) ps.setString(i++, Crypto.blindIndex(dob.toString()));
            if (status != null && !status.isBlank()) ps.setString(i, status);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
        }
        return out;
    }
}
