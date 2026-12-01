package airline.tools;

import airline.Db;
import airline.Session;
import airline.dao.*;
import airline.model.Models.*;
import airline.security.Crypto;
import airline.security.Signer;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.*;
import java.time.LocalDate;

/**
 * Usage:
 *   java airline.tools.Bootstrap genkeys   -> prints fresh AIRLINE_ENC_KEY / AIRLINE_HMAC_KEY and creates the receipt signing keys
 *   java airline.tools.Bootstrap           -> seeds staff accounts, passengers and bookings (needs the env vars set)
 * Sample staff passwords come from AIRLINE_BOOTSTRAP_PASSWORD, or are random and printed ONCE.
 */
public class Bootstrap {
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equalsIgnoreCase("genkeys")) {
            Signer.generateKeysIfMissing();
            System.out.println("Set these environment variables (keep them secret, do not commit):");
            System.out.println("AIRLINE_ENC_KEY=" + Crypto.newKey());
            System.out.println("AIRLINE_HMAC_KEY=" + Crypto.newKey());
            System.out.println("Receipt signing keys are in ./keys (receipt_private.key must stay private).");
            return;
        }
        Signer.generateKeysIfMissing();
        try (Connection c = Db.get(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM app_user")) {
            rs.next();
            if (rs.getInt(1) > 0) { System.out.println("Database already seeded - nothing to do."); return; }
        }
        String shared = System.getenv("AIRLINE_BOOTSTRAP_PASSWORD");
        boolean generated = shared == null || shared.isBlank();
        String[][] staff = {{"admin", "ADMIN"}, {"sales1", "SALES"}, {"agent1", "AGENT"}};
        int adminId = 0;
        System.out.println("Staff accounts created:");
        for (String[] s : staff) {
            String pw = generated ? randomPassword() : shared;
            int id = UserDAO.insert(s[0], pw.toCharArray(), s[1], null);
            if (s[1].equals("ADMIN")) adminId = id;
            System.out.printf("  %-8s %-6s password: %s%n", s[0], s[1], generated ? pw : "(AIRLINE_BOOTSTRAP_PASSWORD)");
        }
        if (generated) System.out.println("Write these down now - they are not stored anywhere.");

        Session.start(new AppUser(adminId, "admin", "ADMIN", true, null));   // so audit rows and receipts name the admin

        int[] p = new int[6];
        p[0] = PassengerDAO.create(new Passenger(0, "Reyes", "+639171234567", "reyes@example.com", LocalDate.of(1995, 3, 14), "P1234567A", "ACTIVE"));
        p[1] = PassengerDAO.create(new Passenger(0, "Santos", "+639189876543", "santos@example.com", LocalDate.of(1988, 7, 2), "P7654321B", "ACTIVE"));
        p[2] = PassengerDAO.create(new Passenger(0, "Cruz", "+639205551234", "cruz@example.com", LocalDate.of(1995, 3, 14), "P1112223C", "ACTIVE"));
        p[3] = PassengerDAO.create(new Passenger(0, "Garcia", "+639175550000", "garcia@example.com", LocalDate.of(2001, 11, 30), "P4445556D", "ACTIVE"));
        p[4] = PassengerDAO.create(new Passenger(0, "Lim", "+639266667777", "lim@example.com", LocalDate.of(1979, 1, 25), "P8889990E", "ACTIVE"));
        p[5] = PassengerDAO.create(new Passenger(0, "Tan", "+639331112222", "tan@example.com", LocalDate.of(1990, 5, 9), "P3332221F", "INACTIVE"));

        // PR101 on 2026-11-01: 3 confirmed sales totalling 13,900.00 (matches the expected report value in airline_queries.sql)
        LocalDate nov1 = LocalDate.of(2026, 11, 1), nov2 = LocalDate.of(2026, 11, 2);
        book(p[0], "PR101", nov1, "12A", "ECONOMY", "CONFIRMED", "4500.00");
        book(p[1], "PR101", nov1, "12B", "ECONOMY", "CONFIRMED", "5400.00");
        book(p[2], "PR101", nov1, "14C", "BUSINESS", "CONFIRMED", "4000.00");
        book(p[3], "PR101", nov1, "15D", "ECONOMY", "CANCELLED", "4500.00");   // cancelled: not counted as a sale
        book(p[0], "5J563", nov2, "3A", "ECONOMY", "CONFIRMED", "3200.00");
        book(p[4], "5J563", nov2, "3B", "ECONOMY", "PENDING", "3200.00");
        book(p[1], "PR505", nov2, "1A", "FIRST", "CONFIRMED", "58000.00");
        book(p[3], "PR2981", nov2, "20F", "ECONOMY", "CONFIRMED", "2800.00");
        Session.end();
        System.out.println("Seeded 6 passengers and 8 bookings. You can now run airline.Main.");
    }

    private static void book(int pax, String flight, LocalDate d, String seat, String cls, String st, String fare) throws Exception {
        BookingDAO.create(new Booking(0, pax, flight, d, seat, cls, st, new BigDecimal(fare)));
    }

    private static String randomPassword() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder("Aa1");   // guarantees the password policy
        for (int i = 0; i < 11; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        return sb.toString();
    }
}
