package airline.dao;

import airline.Db;
import airline.Session;
import airline.model.Models.Receipt;
import airline.security.Signer;

import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One digitally signed receipt per confirmed booking (REQ-10). The table is append-only. */
public final class ReceiptDAO {
    private ReceiptDAO() {}

    /** Called inside the booking transaction. Does nothing if the booking already has a receipt. */
    static void issueIfMissing(Connection c, int bookingId, int passengerId, String flight, String seat,
                               String cls, java.math.BigDecimal fare) throws Exception {
        try (PreparedStatement chk = c.prepareStatement("SELECT 1 FROM receipt WHERE booking_id=?")) {
            chk.setInt(1, bookingId);
            try (ResultSet rs = chk.executeQuery()) { if (rs.next()) return; }
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        String no = String.format("RCP-%s-%06d", LocalDate.now().toString().replace("-", ""), bookingId);
        // No personal data in the payload - only IDs, so the receipt can be shown/verified safely.
        String payload = String.format("receipt=%s;booking=%d;passenger=%d;flight=%s;seat=%s;class=%s;fare=%s;issued=%s",
                no, bookingId, passengerId, flight, seat, cls, fare.toPlainString(), now);
        String sig = Signer.sign(payload);
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO receipt (receipt_no, booking_id, issued_at, issued_by, payload, signature) VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, no);
            ps.setInt(2, bookingId);
            ps.setTimestamp(3, Timestamp.valueOf(now));
            ps.setInt(4, Session.isLoggedIn() ? Session.user().userId() : 0);
            ps.setString(5, payload);
            ps.setString(6, sig);
            ps.executeUpdate();
        }
    }

    public static Receipt findByBooking(int bookingId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT receipt_id, receipt_no, booking_id, issued_at, issued_by, payload, signature " +
                        "FROM receipt WHERE booking_id=? ORDER BY receipt_id DESC LIMIT 1")) {
            ps.setInt(1, bookingId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Receipt(rs.getInt(1), rs.getString(2), rs.getInt(3),
                        rs.getTimestamp(4).toLocalDateTime(), rs.getInt(5), rs.getString(6), rs.getString(7)) : null;
            }
        }
    }

    public static boolean verify(Receipt r) { return Signer.verify(r.payload(), r.signature()); }
}
