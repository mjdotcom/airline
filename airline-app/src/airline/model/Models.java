package airline.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class Models {
    private Models() {}
    public record Passenger(int passengerId, String lastName, String contactNumber, String email,
                            LocalDate dateOfBirth, String passportNumber, String status) {}
    public record Flight(String flightNumber, String airline, String departureAirport, String arrivalAirport,
                         LocalDateTime departure, LocalDateTime arrival, String aircraftType,
                         int availableSeats, String flightStatus) {}
    public record Booking(int bookingId, int passengerId, String flightNumber, LocalDate bookingDate,
                          String seatNumber, String ticketClass, String bookingStatus, BigDecimal totalFare) {}
    public record AppUser(int userId, String username, String role, boolean active,
                          LocalDate accountExpires) {}
    public record Receipt(int receiptId, String receiptNo, int bookingId, LocalDateTime issuedAt,
                          int issuedBy, String payload, String signature) {}
    public record SalesRow(String flightNumber, String airline, LocalDate day, int totalSales, BigDecimal revenue) {}
}
