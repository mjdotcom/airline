package airline.dao;

import airline.Db;
import airline.Session;
import airline.model.Models.Flight;
import airline.security.Guard;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

public final class FlightDAO {
    private FlightDAO() {}
    public static final List<String> STATUSES = List.of("SCHEDULED", "DELAYED", "CANCELLED", "DEPARTED", "ARRIVED");
    private static final Pattern NUMBER = Pattern.compile("^[A-Z0-9]{2,10}$");
    private static final String COLS = "flight_number, airline, departure_airport, arrival_airport, departure_datetime, " +
            "arrival_datetime, aircraft_type, available_seats, flight_status";

    public static void validate(Flight f) {
        if (f.flightNumber() == null || !NUMBER.matcher(f.flightNumber().trim().toUpperCase()).matches())
            throw new IllegalArgumentException("Flight number: 2-10 letters/digits (e.g. PR101).");
        if (blank(f.airline()) || f.airline().length() > 50) throw new IllegalArgumentException("Airline is required (max 50).");
        if (blank(f.departureAirport()) || blank(f.arrivalAirport()))
            throw new IllegalArgumentException("Departure and arrival airports are required.");
        if (f.departureAirport().trim().equalsIgnoreCase(f.arrivalAirport().trim()))
            throw new IllegalArgumentException("Departure and arrival airports must be different.");
        if (f.departure() == null || f.arrival() == null) throw new IllegalArgumentException("Departure and arrival date/time are required.");
        if (!f.arrival().isAfter(f.departure())) throw new IllegalArgumentException("Arrival must be after departure.");
        if (blank(f.aircraftType()) || f.aircraftType().length() > 30) throw new IllegalArgumentException("Aircraft type is required (max 30).");
        if (f.availableSeats() < 0 || f.availableSeats() > 900) throw new IllegalArgumentException("Available seats must be 0-900.");
        if (!STATUSES.contains(f.flightStatus())) throw new IllegalArgumentException("Invalid flight status.");
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static Flight map(ResultSet rs) throws SQLException {
        return new Flight(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getTimestamp(5).toLocalDateTime(), rs.getTimestamp(6).toLocalDateTime(), rs.getString(7),
                rs.getInt(8), rs.getString(9));
    }

    private static void bind(PreparedStatement ps, Flight f, int start) throws SQLException {
        ps.setString(start, f.airline().trim());
        ps.setString(start + 1, f.departureAirport().trim());
        ps.setString(start + 2, f.arrivalAirport().trim());
        ps.setTimestamp(start + 3, Timestamp.valueOf(f.departure()));
        ps.setTimestamp(start + 4, Timestamp.valueOf(f.arrival()));
        ps.setString(start + 5, f.aircraftType().trim());
        ps.setInt(start + 6, f.availableSeats());
        ps.setString(start + 7, f.flightStatus());
    }

    public static void create(Flight f) throws SQLException {
        Guard.require(Session.canWriteFlights(), "add a flight");
        validate(f);
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO flight (airline, departure_airport, arrival_airport, departure_datetime, arrival_datetime, " +
                        "aircraft_type, available_seats, flight_status, flight_number) VALUES (?,?,?,?,?,?,?,?,?)")) {
            bind(ps, f, 1);
            ps.setString(9, f.flightNumber().trim().toUpperCase());
            ps.executeUpdate();
        } catch (SQLException e) {
            if (Db.isDuplicate(e)) throw new IllegalArgumentException("Flight number already exists.");
            throw e;
        }
    }

    public static boolean update(Flight f) throws SQLException {
        Guard.require(Session.canWriteFlights(), "update a flight");
        validate(f);
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE flight SET airline=?, departure_airport=?, arrival_airport=?, departure_datetime=?, " +
                        "arrival_datetime=?, aircraft_type=?, available_seats=?, flight_status=? WHERE flight_number=?")) {
            bind(ps, f, 1);
            ps.setString(9, f.flightNumber().trim().toUpperCase());
            return ps.executeUpdate() > 0;
        }
    }

    public static boolean delete(String flightNumber) throws SQLException {
        Guard.require(Session.canDelete(), "delete a flight");
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM flight WHERE flight_number=?")) {
            ps.setString(1, flightNumber);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (Db.isFkViolation(e))
                throw new IllegalArgumentException("This flight has bookings and cannot be deleted.\nSet its status to CANCELLED instead.");
            throw e;
        }
    }

    public static Flight findByNumber(String n) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM flight WHERE flight_number=?")) {
            ps.setString(1, n);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
        }
    }

    public static List<Flight> findAll() throws SQLException { return search(null, null, null); }

    /** Any argument may be null/blank to ignore it. Date uses a range so the index can be used. */
    public static List<Flight> search(LocalDate departureDate, String arrivalAirport, String status) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT " + COLS + " FROM flight WHERE 1=1");
        if (departureDate != null) sql.append(" AND departure_datetime >= ? AND departure_datetime < ?");
        if (!blank(arrivalAirport)) sql.append(" AND arrival_airport LIKE ?");
        if (!blank(status)) sql.append(" AND flight_status = ?");
        sql.append(" ORDER BY departure_datetime");
        List<Flight> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int i = 1;
            if (departureDate != null) {
                ps.setTimestamp(i++, Timestamp.valueOf(departureDate.atStartOfDay()));
                ps.setTimestamp(i++, Timestamp.valueOf(departureDate.plusDays(1).atStartOfDay()));
            }
            if (!blank(arrivalAirport)) ps.setString(i++, "%" + arrivalAirport.trim() + "%");
            if (!blank(status)) ps.setString(i, status);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
        }
        return out;
    }
}
