-- =====================================================================
-- MCO3 NOTE: the passenger table is now ENCRYPTED by the application (REQ-01).
--   contact_number, email, date_of_birth, passport_number  = AES-256-GCM ciphertext (unreadable here)
--   passport_idx, dob_idx                                  = HMAC-SHA256 blind indexes
-- So a query such as  WHERE date_of_birth = '1995-03-14'  no longer matches. The application computes
-- the HMAC of the date and compares dob_idx instead (PassengerDAO.findByDobAndStatus). The queries
-- below are for reading the structure and for demonstration; the app itself always goes through
-- the DAOs, which also apply access control, masking and auditing.
-- =====================================================================
USE airline_ticketing;
-- "?" marks are JDBC PreparedStatement parameters.
-- The sample values after "--" show what to test with.

-- =====================================================
-- SECTION 4.0 REPORT: Sales Flight report
-- Total number of sales on a given flight for a given day
-- =====================================================
SELECT f.flight_number,
       f.airline,
       b.booking_date,
       COUNT(b.booking_id)           AS total_sales,
       COALESCE(SUM(b.total_fare),0) AS total_revenue
FROM flight f
LEFT JOIN booking b
       ON b.flight_number = f.flight_number
      AND b.booking_date  = ?              -- '2026-11-01'
      AND b.booking_status = 'CONFIRMED'   -- remove this line if every booking counts as a sale
WHERE f.flight_number = ?                  -- 'PR101'
GROUP BY f.flight_number, f.airline, b.booking_date;
-- Expected for PR101 on 2026-11-01: total_sales = 3, total_revenue = 13900.00

-- =====================================================
-- PASSENGER
-- =====================================================
-- View one passenger
SELECT * FROM passenger WHERE passenger_id = ?;

-- View all passengers
SELECT * FROM passenger ORDER BY last_name;

-- View by date of birth and status
SELECT * FROM passenger
WHERE dob_idx = ? AND status = ?;          -- ? = HMAC-SHA256 of '1995-03-14' computed by the app

-- Passenger together with related bookings (LEFT JOIN keeps passengers with no bookings)
SELECT p.*, b.booking_id, b.flight_number, b.booking_date,
       b.seat_number, b.ticket_class, b.booking_status, b.total_fare
FROM passenger p
LEFT JOIN booking b ON b.passenger_id = p.passenger_id
WHERE p.passenger_id = ?;

-- =====================================================
-- FLIGHT
-- =====================================================
-- View one flight
SELECT * FROM flight WHERE flight_number = ?;

-- View all flights
SELECT * FROM flight ORDER BY departure_datetime;

-- View by departure date, arrival airport, and flight status
SELECT * FROM flight
WHERE DATE(departure_datetime) = ?         -- '2026-11-12'
  AND arrival_airport = ?                  -- 'Cebu (CEB)'
  AND flight_status   = ?;                 -- 'SCHEDULED'

-- Flight together with related bookings
SELECT f.*, b.booking_id, b.passenger_id, b.booking_date,
       b.seat_number, b.ticket_class, b.booking_status, b.total_fare
FROM flight f
LEFT JOIN booking b ON b.flight_number = f.flight_number
WHERE f.flight_number = ?;

-- =====================================================
-- BOOKING
-- =====================================================
-- View one booking
SELECT * FROM booking WHERE booking_id = ?;

-- View all bookings
SELECT * FROM booking ORDER BY booking_date DESC;

-- View by booking date, ticket class, and booking status
SELECT * FROM booking
WHERE booking_date   = ?                   -- '2026-11-01'
  AND ticket_class   = ?                   -- 'ECONOMY'
  AND booking_status = ?;                  -- 'CONFIRMED'

-- Booking together with related passenger and flight details
SELECT b.*,
       p.last_name, p.contact_number, p.email, p.passport_number,
       f.airline, f.departure_airport, f.arrival_airport,
       f.departure_datetime, f.arrival_datetime, f.flight_status
FROM booking b
JOIN passenger p ON p.passenger_id  = b.passenger_id
JOIN flight    f ON f.flight_number = b.flight_number
WHERE b.booking_id = ?;

-- =====================================================
-- BOOKING WRITE (run in ONE transaction from Java)
-- =====================================================
-- 1) INSERT INTO booking (...) VALUES (?,?,?,?,?,?,?,?);
-- 2) UPDATE flight SET available_seats = available_seats - 1
--    WHERE flight_number = ? AND available_seats > 0;
--    -> if 0 rows updated, roll back (flight is full)
