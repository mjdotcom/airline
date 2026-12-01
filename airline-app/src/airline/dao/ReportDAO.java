package airline.dao;

import airline.Db;
import airline.Session;
import airline.model.Models.SalesRow;
import airline.security.Guard;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/** Section 4.0 report: total sales on a given flight for a given day (count AND revenue). */
public final class ReportDAO {
    private ReportDAO() {}

    /** A sale = a booking made on that day (booking_date). confirmedOnly=false counts every booking. */
    public static SalesRow salesForFlight(String flight, LocalDate day, boolean confirmedOnly) throws SQLException {
        Guard.require(Session.canReport(), "generate the sales report");
        String sql = "SELECT f.flight_number, f.airline, COUNT(b.booking_id), COALESCE(SUM(b.total_fare),0) " +
                "FROM flight f LEFT JOIN booking b ON b.flight_number = f.flight_number AND b.booking_date = ? " +
                (confirmedOnly ? "AND b.booking_status = 'CONFIRMED' " : "") +
                "WHERE f.flight_number = ? GROUP BY f.flight_number, f.airline";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(day));
            ps.setString(2, flight);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new SalesRow(rs.getString(1), rs.getString(2), day, rs.getInt(3), rs.getBigDecimal(4)) : null;
            }
        }
    }

    /** Same report for every flight that had sales on the day (extra breakdown table). */
    public static List<SalesRow> salesAllFlights(LocalDate day, boolean confirmedOnly) throws SQLException {
        Guard.require(Session.canReport(), "generate the sales report");
        String sql = "SELECT f.flight_number, f.airline, COUNT(b.booking_id), COALESCE(SUM(b.total_fare),0) " +
                "FROM booking b JOIN flight f ON f.flight_number = b.flight_number WHERE b.booking_date = ? " +
                (confirmedOnly ? "AND b.booking_status = 'CONFIRMED' " : "") +
                "GROUP BY f.flight_number, f.airline ORDER BY f.flight_number";
        List<SalesRow> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, java.sql.Date.valueOf(day));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new SalesRow(rs.getString(1), rs.getString(2), day, rs.getInt(3), rs.getBigDecimal(4)));
            }
        }
        return out;
    }
}
