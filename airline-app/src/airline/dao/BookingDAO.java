package airline.dao;

import airline.Db;
import airline.Session;
import airline.model.Models.*;
import airline.security.Crypto;
import airline.security.Guard;
import airline.security.Mask;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Booking CRUD. Every write that changes whether a booking holds a seat runs in ONE transaction that
 * also adjusts flight.available_seats (decrement on book, restore on cancel/delete/move), so the
 * counter can never drift. Do NOT also add a seat-restoring trigger in SQL, or seats get counted twice.
 * A booking holds a seat while its status is CONFIRMED or PENDING.
 */
public final class BookingDAO {
    private BookingDAO() {}
    public static final List<String> CLASSES = List.of("ECONOMY", "BUSINESS", "FIRST");
    public static final List<String> STATUSES = List.of("CONFIRMED", "PENDING", "CANCELLED");
    private static final Pattern SEAT = Pattern.compile("^[0-9]{1,3}[A-F]$");
    private static final String COLS = "booking_id, passenger_id, flight_number, booking_date, seat_number, " +
            "ticket_class, booking_status, total_fare";

    /** Booking with passenger and flight details (for the "view together" function). */
    public record Detail(Booking booking, String lastName, String contact, String email, String passport, Flight flight) {}

    public static void validate(Booking b) {
        if (b.passengerId() <= 0) throw new IllegalArgumentException("Choose a passenger (enter a valid passenger ID).");
        if (b.flightNumber() == null || b.flightNumber().isBlank()) throw new IllegalArgumentException("Flight number is required.");
        if (b.bookingDate() == null) throw new IllegalArgumentException("Booking date is required (yyyy-mm-dd).");
        if (b.seatNumber() == null || !SEAT.matcher(b.seatNumber().trim().toUpperCase()).matches())
            throw new IllegalArgumentException("Seat number format: row + letter A-F (e.g. 12A).");
        if (!CLASSES.contains(b.ticketClass())) throw new IllegalArgumentException("Invalid ticket class.");
        if (!STATUSES.contains(b.bookingStatus())) throw new IllegalArgumentException("Invalid booking status.");
        if (b.totalFare() == null || b.totalFare().signum() < 0 || b.totalFare().compareTo(new BigDecimal("99999999.99")) > 0)
            throw new IllegalArgumentException("Total fare must be between 0 and 99,999,999.99.");
    }

    private static boolean holds(String status) { return !"CANCELLED".equals(status); }

    private static Booking map(ResultSet rs) throws SQLException {
        return new Booking(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getString(5),
                rs.getString(6), rs.getString(7), rs.getBigDecimal(8));
    }

    // ---------- seat accounting helpers (call inside a transaction) ----------

    private static void acquire(Connection c, String flight, String seat, int passengerId, int excludeBookingId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT flight_status FROM flight WHERE flight_number=? FOR UPDATE")) {
            ps.setString(1, flight);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Flight " + flight + " does not exist.");
                String st = rs.getString(1);
                if (st.equals("CANCELLED") || st.equals("DEPARTED") || st.equals("ARRIVED"))
                    throw new IllegalArgumentException("Flight " + flight + " is " + st + " and cannot take bookings.");
            }
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT status FROM passenger WHERE passenger_id=?")) {
            ps.setInt(1, passengerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Passenger " + passengerId + " does not exist.");
                if (!rs.getString(1).equals("ACTIVE")) throw new IllegalArgumentException("Passenger " + passengerId + " is INACTIVE.");
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT booking_id FROM booking WHERE flight_number=? AND seat_number=? AND booking_status<>'CANCELLED' " +
                        "AND booking_id<>? FOR UPDATE")) {
            ps.setString(1, flight);
            ps.setString(2, seat);
            ps.setInt(3, excludeBookingId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) throw new IllegalArgumentException("Seat " + seat + " on " + flight + " is already booked.");
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE flight SET available_seats = available_seats - 1 WHERE flight_number=? AND available_seats > 0")) {
            ps.setString(1, flight);
            if (ps.executeUpdate() == 0) throw new IllegalArgumentException("Flight " + flight + " is full.");
        }
    }

    private static void release(Connection c, String flight) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE flight SET available_seats = available_seats + 1 WHERE flight_number=?")) {
            ps.setString(1, flight);
            ps.executeUpdate();
        }
    }

    private static Exception friendly(Exception e) {
        if (e instanceof SQLException se) {
            if (Db.isDuplicate(se))
                return new IllegalArgumentException("That seat is already used on this flight (a cancelled booking may still own it).");
            if (Db.isFkViolation(se)) return new IllegalArgumentException("Passenger or flight does not exist.");
        }
        return e;
    }

    // ---------- CRUD ----------

    public static int create(Booking b) throws Exception {
        Guard.require(Session.canWriteCore(), "add a booking");
        validate(b);
        String seat = b.seatNumber().trim().toUpperCase();
        try {
            return Db.tx(c -> {
                if (holds(b.bookingStatus())) acquire(c, b.flightNumber(), seat, b.passengerId(), 0);
                int id;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO booking (passenger_id, flight_number, booking_date, seat_number, ticket_class, " +
                                "booking_status, total_fare) VALUES (?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, b.passengerId());
                    ps.setString(2, b.flightNumber());
                    ps.setDate(3, java.sql.Date.valueOf(b.bookingDate()));
                    ps.setString(4, seat);
                    ps.setString(5, b.ticketClass());
                    ps.setString(6, b.bookingStatus());
                    ps.setBigDecimal(7, b.totalFare());
                    ps.executeUpdate();
                    try (ResultSet k = ps.getGeneratedKeys()) { k.next(); id = k.getInt(1); }
                }
                if (b.bookingStatus().equals("CONFIRMED"))
                    ReceiptDAO.issueIfMissing(c, id, b.passengerId(), b.flightNumber(), seat, b.ticketClass(), b.totalFare());
                return id;
            });
        } catch (Exception e) { throw friendly(e); }
    }

    public static void update(Booking b) throws Exception {
        Guard.require(Session.canWriteCore(), "update a booking");
        validate(b);
        String seat = b.seatNumber().trim().toUpperCase();
        try {
            Db.tx(c -> {
                Booking old;
                try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM booking WHERE booking_id=? FOR UPDATE")) {
                    ps.setInt(1, b.bookingId());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Booking no longer exists.");
                        old = map(rs);
                    }
                }
                boolean oldH = holds(old.bookingStatus()), newH = holds(b.bookingStatus());
                boolean sameSlot = oldH && newH && old.flightNumber().equals(b.flightNumber()) && old.seatNumber().equals(seat);
                if (oldH && !sameSlot) release(c, old.flightNumber());
                if (newH && !sameSlot) acquire(c, b.flightNumber(), seat, b.passengerId(), b.bookingId());
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE booking SET passenger_id=?, flight_number=?, booking_date=?, seat_number=?, ticket_class=?, " +
                                "booking_status=?, total_fare=? WHERE booking_id=?")) {
                    ps.setInt(1, b.passengerId());
                    ps.setString(2, b.flightNumber());
                    ps.setDate(3, java.sql.Date.valueOf(b.bookingDate()));
                    ps.setString(4, seat);
                    ps.setString(5, b.ticketClass());
                    ps.setString(6, b.bookingStatus());
                    ps.setBigDecimal(7, b.totalFare());
                    ps.setInt(8, b.bookingId());
                    ps.executeUpdate();
                }
                if (b.bookingStatus().equals("CONFIRMED"))
                    ReceiptDAO.issueIfMissing(c, b.bookingId(), b.passengerId(), b.flightNumber(), seat, b.ticketClass(), b.totalFare());
                return null;
            });
        } catch (Exception e) { throw friendly(e); }
    }

    public static void delete(int bookingId) throws Exception {
        Guard.require(Session.canDelete(), "delete a booking");
        Db.tx(c -> {
            Booking old;
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM booking WHERE booking_id=? FOR UPDATE")) {
                ps.setInt(1, bookingId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Booking no longer exists.");
                    old = map(rs);
                }
            }
            if (holds(old.bookingStatus())) release(c, old.flightNumber());
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM booking WHERE booking_id=?")) {
                ps.setInt(1, bookingId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    // ---------- views ----------

    public static Booking findById(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM booking WHERE booking_id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
        }
    }

    public static List<Booking> findAll() throws SQLException { return search(null, null, null); }

    public static List<Booking> search(LocalDate date, String cls, String status) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT " + COLS + " FROM booking WHERE 1=1");
        if (date != null) sql.append(" AND booking_date = ?");
        if (cls != null && !cls.isBlank()) sql.append(" AND ticket_class = ?");
        if (status != null && !status.isBlank()) sql.append(" AND booking_status = ?");
        sql.append(" ORDER BY booking_date DESC, booking_id DESC");
        List<Booking> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int i = 1;
            if (date != null) ps.setDate(i++, java.sql.Date.valueOf(date));
            if (cls != null && !cls.isBlank()) ps.setString(i++, cls);
            if (status != null && !status.isBlank()) ps.setString(i, status);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
        }
        return out;
    }

    public static List<Booking> findByPassenger(int passengerId) throws SQLException { return by("passenger_id", passengerId); }
    public static List<Booking> findByFlight(String flight) throws SQLException { return by("flight_number", flight); }

    private static List<Booking> by(String col, Object val) throws SQLException {
        List<Booking> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT " + COLS + " FROM booking WHERE " + col + "=? ORDER BY booking_date DESC, booking_id DESC")) {
            ps.setObject(1, val);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
        }
        return out;
    }

    /** Booking + passenger + flight, with the same PII masking rules as PassengerDAO. */
    public static Detail findDetail(int bookingId) throws SQLException {
        Booking b = findById(bookingId);
        if (b == null) return null;
        Passenger p = PassengerDAO.findById(b.passengerId());     // already masked for SALES
        Flight f = FlightDAO.findByNumber(b.flightNumber());
        return new Detail(b, p == null ? "" : p.lastName(), p == null ? "" : p.contactNumber(),
                p == null ? "" : p.email(), p == null ? "" : p.passportNumber(), f);
    }
}
