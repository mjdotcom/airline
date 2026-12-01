-- =====================================================================
-- Airline Ticketing: SECURED schema (MCO3)
-- Run as a MySQL admin (e.g. root), then run airline_db_user.sql.
-- WARNING: DROP DATABASE wipes existing data (same behaviour as the original script).
--
-- Sample passengers, bookings and staff accounts are NOT in this file:
-- passenger data must be encrypted by the application, and passwords must be hashed,
-- so they are created by  java airline.tools.Bootstrap  (see README_SECURITY.md).
-- =====================================================================
DROP DATABASE IF EXISTS airline_ticketing;
CREATE DATABASE airline_ticketing CHARACTER SET utf8mb4;
USE airline_ticketing;

-- ---------- CORE TABLES ----------

-- [SEC] REQ-01 | C-01 | RI-01 | OWASP A02 Cryptographic Failures
-- contact_number, email, date_of_birth and passport_number hold AES-256-GCM ciphertext
-- (Base64 text produced by the application), never plaintext.
-- passport_idx / dob_idx are HMAC-SHA256 "blind indexes": they let us enforce UNIQUE passports
-- and filter by date of birth without the database ever seeing the plaintext.
-- last_name stays plaintext so staff can sort and search (documented trade-off, see README).
CREATE TABLE passenger (
  passenger_id    INT AUTO_INCREMENT PRIMARY KEY,
  last_name       VARCHAR(50)  NOT NULL,
  contact_number  VARCHAR(255) NOT NULL,
  email           VARCHAR(255) NOT NULL,
  date_of_birth   VARCHAR(255) NOT NULL,
  passport_number VARCHAR(255) NOT NULL,
  passport_idx    CHAR(64)     NOT NULL UNIQUE,
  dob_idx         CHAR(64)     NOT NULL,
  status          ENUM('ACTIVE','INACTIVE') NOT NULL DEFAULT 'ACTIVE',
  INDEX idx_passenger_dob_status (dob_idx, status)
);

CREATE TABLE flight (
  flight_number      VARCHAR(10) PRIMARY KEY,
  airline            VARCHAR(50) NOT NULL,
  departure_airport  VARCHAR(50) NOT NULL,
  arrival_airport    VARCHAR(50) NOT NULL,
  departure_datetime DATETIME    NOT NULL,
  arrival_datetime   DATETIME    NOT NULL,
  aircraft_type      VARCHAR(30) NOT NULL,
  available_seats    INT         NOT NULL CHECK (available_seats >= 0),
  flight_status      ENUM('SCHEDULED','DELAYED','CANCELLED','DEPARTED','ARRIVED') NOT NULL,
  CHECK (arrival_datetime > departure_datetime)
);

-- [SEC] REQ-04 | C-05 | RI-07 -- UNIQUE (flight_number, seat_number) is the database-level
-- backstop against double booking; the application also takes row locks (SELECT ... FOR UPDATE).
CREATE TABLE booking (
  booking_id     INT AUTO_INCREMENT PRIMARY KEY,
  passenger_id   INT         NOT NULL,
  flight_number  VARCHAR(10) NOT NULL,
  booking_date   DATE        NOT NULL,
  seat_number    VARCHAR(5)  NOT NULL,
  ticket_class   ENUM('ECONOMY','BUSINESS','FIRST') NOT NULL,
  booking_status ENUM('CONFIRMED','CANCELLED','PENDING') NOT NULL,
  total_fare     DECIMAL(10,2) NOT NULL CHECK (total_fare >= 0),
  FOREIGN KEY (passenger_id)  REFERENCES passenger(passenger_id),
  FOREIGN KEY (flight_number) REFERENCES flight(flight_number),
  UNIQUE (flight_number, seat_number)
);

-- ---------- SECURITY TABLES ----------

-- [SEC] REQ-07 | RI-09 | OWASP A07 Identification and Authentication Failures
-- password_hash = PBKDF2-HMAC-SHA256 (salted, 600k iterations); plaintext passwords are never stored.
-- failed_attempts / locked_until implement brute-force lockout (TM-09).
-- account_expires implements "access ends with the contract" (Privacy by Design, credentials).
CREATE TABLE app_user (
  user_id         INT AUTO_INCREMENT PRIMARY KEY,
  username        VARCHAR(40)  NOT NULL UNIQUE,
  password_hash   VARCHAR(200) NOT NULL,
  role            ENUM('ADMIN','SALES','AGENT') NOT NULL,
  active          TINYINT(1)   NOT NULL DEFAULT 1,
  failed_attempts INT          NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
  locked_until    DATETIME     NULL,
  account_expires DATE         NULL,
  last_login      DATETIME     NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- [SEC] REQ-09 | C-03 | RI-02 | OWASP A09 Security Logging and Monitoring Failures
-- Written ONLY by the triggers below (which run with the privileges of the account that created
-- them). The application account gets SELECT only, so it cannot forge or edit this log.
CREATE TABLE audit_log (
  audit_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_time  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  table_name  VARCHAR(30)  NOT NULL,
  operation   ENUM('INSERT','UPDATE','DELETE') NOT NULL,
  record_key  VARCHAR(40)  NOT NULL,
  app_user_id INT          NOT NULL,              -- 0 = no signed-in user (setup / system)
  db_user     VARCHAR(100) NOT NULL,
  old_values  JSON NULL,
  new_values  JSON NULL
);

-- Login / logout / lockout / access-denied events (A-07 "Logs: Login").
-- No FK on purpose: failed logins for unknown usernames must still be recorded.
CREATE TABLE security_log (
  log_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_time  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  event_type  VARCHAR(30)  NOT NULL,
  user_id     INT          NULL,
  username    VARCHAR(40)  NULL,
  detail      VARCHAR(200) NULL,
  session_ref CHAR(12)     NULL
);

-- [SEC] REQ-10 | RI-01, RI-02 -- non-repudiation: one digitally signed (ECDSA P-256) receipt per
-- confirmed booking. No FK to booking so a receipt survives even if the booking row is removed.
CREATE TABLE receipt (
  receipt_id  INT AUTO_INCREMENT PRIMARY KEY,
  receipt_no  VARCHAR(30)  NOT NULL UNIQUE,
  booking_id  INT          NOT NULL,
  issued_at   DATETIME     NOT NULL,
  issued_by   INT          NOT NULL,
  payload     VARCHAR(600) NOT NULL,
  signature   VARCHAR(200) NOT NULL,
  INDEX idx_receipt_booking (booking_id)
);

-- ---------- TRIGGERS ----------
DELIMITER $$

-- ===== audit: booking (REQ-09) =====
CREATE TRIGGER trg_booking_ai AFTER INSERT ON booking FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, new_values)
  VALUES ('booking', 'INSERT', NEW.booking_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('passenger_id', NEW.passenger_id, 'flight_number', NEW.flight_number,
                      'booking_date', NEW.booking_date, 'seat_number', NEW.seat_number,
                      'ticket_class', NEW.ticket_class, 'booking_status', NEW.booking_status,
                      'total_fare', NEW.total_fare));
END$$

CREATE TRIGGER trg_booking_au AFTER UPDATE ON booking FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values, new_values)
  VALUES ('booking', 'UPDATE', NEW.booking_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('passenger_id', OLD.passenger_id, 'flight_number', OLD.flight_number,
                      'booking_date', OLD.booking_date, 'seat_number', OLD.seat_number,
                      'ticket_class', OLD.ticket_class, 'booking_status', OLD.booking_status,
                      'total_fare', OLD.total_fare),
          JSON_OBJECT('passenger_id', NEW.passenger_id, 'flight_number', NEW.flight_number,
                      'booking_date', NEW.booking_date, 'seat_number', NEW.seat_number,
                      'ticket_class', NEW.ticket_class, 'booking_status', NEW.booking_status,
                      'total_fare', NEW.total_fare));
END$$

CREATE TRIGGER trg_booking_ad AFTER DELETE ON booking FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values)
  VALUES ('booking', 'DELETE', OLD.booking_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('passenger_id', OLD.passenger_id, 'flight_number', OLD.flight_number,
                      'booking_date', OLD.booking_date, 'seat_number', OLD.seat_number,
                      'ticket_class', OLD.ticket_class, 'booking_status', OLD.booking_status,
                      'total_fare', OLD.total_fare));
END$$

-- ===== audit: flight (REQ-09) =====
CREATE TRIGGER trg_flight_ai AFTER INSERT ON flight FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, new_values)
  VALUES ('flight', 'INSERT', NEW.flight_number, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('departure_datetime', NEW.departure_datetime, 'arrival_datetime', NEW.arrival_datetime,
                      'available_seats', NEW.available_seats, 'flight_status', NEW.flight_status));
END$$

CREATE TRIGGER trg_flight_au AFTER UPDATE ON flight FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values, new_values)
  VALUES ('flight', 'UPDATE', NEW.flight_number, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('departure_datetime', OLD.departure_datetime, 'arrival_datetime', OLD.arrival_datetime,
                      'available_seats', OLD.available_seats, 'flight_status', OLD.flight_status),
          JSON_OBJECT('departure_datetime', NEW.departure_datetime, 'arrival_datetime', NEW.arrival_datetime,
                      'available_seats', NEW.available_seats, 'flight_status', NEW.flight_status));
END$$

CREATE TRIGGER trg_flight_ad AFTER DELETE ON flight FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values)
  VALUES ('flight', 'DELETE', OLD.flight_number, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('departure_datetime', OLD.departure_datetime, 'flight_status', OLD.flight_status));
END$$

-- ===== audit: passenger (REQ-09) =====
-- PII values are deliberately NOT copied into the log (data minimisation): only the status and
-- flags telling WHICH sensitive fields changed.
CREATE TRIGGER trg_passenger_ai AFTER INSERT ON passenger FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, new_values)
  VALUES ('passenger', 'INSERT', NEW.passenger_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('status', NEW.status));
END$$

CREATE TRIGGER trg_passenger_au AFTER UPDATE ON passenger FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values, new_values)
  VALUES ('passenger', 'UPDATE', NEW.passenger_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('status', OLD.status),
          JSON_OBJECT('status', NEW.status,
                      'last_name_changed', NOT (OLD.last_name <=> NEW.last_name),
                      'passport_changed',  NOT (OLD.passport_idx <=> NEW.passport_idx),
                      'dob_changed',       NOT (OLD.dob_idx <=> NEW.dob_idx)));
END$$

CREATE TRIGGER trg_passenger_ad AFTER DELETE ON passenger FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values)
  VALUES ('passenger', 'DELETE', OLD.passenger_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('status', OLD.status));
END$$

-- ===== audit: staff accounts (REQ-09, RI-09) -- never logs password_hash =====
CREATE TRIGGER trg_user_ai AFTER INSERT ON app_user FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, new_values)
  VALUES ('app_user', 'INSERT', NEW.user_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('username', NEW.username, 'role', NEW.role, 'active', NEW.active,
                      'account_expires', NEW.account_expires));
END$$

CREATE TRIGGER trg_user_au AFTER UPDATE ON app_user FOR EACH ROW
BEGIN
  -- skip the noise of every login (last_login / failed_attempts); log security-relevant changes only
  IF NOT (OLD.role <=> NEW.role AND OLD.active <=> NEW.active
          AND OLD.account_expires <=> NEW.account_expires
          AND OLD.password_hash <=> NEW.password_hash) THEN
    INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values, new_values)
    VALUES ('app_user', 'UPDATE', NEW.user_id, COALESCE(@app_user_id, 0), USER(),
            JSON_OBJECT('role', OLD.role, 'active', OLD.active, 'account_expires', OLD.account_expires),
            JSON_OBJECT('role', NEW.role, 'active', NEW.active, 'account_expires', NEW.account_expires,
                        'password_changed', NOT (OLD.password_hash <=> NEW.password_hash)));
  END IF;
END$$

CREATE TRIGGER trg_user_ad AFTER DELETE ON app_user FOR EACH ROW
BEGIN
  INSERT INTO audit_log (table_name, operation, record_key, app_user_id, db_user, old_values)
  VALUES ('app_user', 'DELETE', OLD.user_id, COALESCE(@app_user_id, 0), USER(),
          JSON_OBJECT('username', OLD.username, 'role', OLD.role));
END$$

-- ===== append-only protection (REQ-09 "immutable, unalterable") =====
-- Even an account that holds UPDATE/DELETE privileges cannot alter these tables while the
-- triggers exist. (Only a DBA who drops the trigger could -- and that DDL is visible in MySQL logs.)
CREATE TRIGGER trg_audit_log_bu BEFORE UPDATE ON audit_log FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_log is append-only'$$
CREATE TRIGGER trg_audit_log_bd BEFORE DELETE ON audit_log FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_log is append-only'$$
CREATE TRIGGER trg_security_log_bu BEFORE UPDATE ON security_log FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'security_log is append-only'$$
CREATE TRIGGER trg_security_log_bd BEFORE DELETE ON security_log FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'security_log is append-only'$$
CREATE TRIGGER trg_receipt_bu BEFORE UPDATE ON receipt FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'receipt is append-only'$$
CREATE TRIGGER trg_receipt_bd BEFORE DELETE ON receipt FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'receipt is append-only'$$

DELIMITER ;

-- ---------- SAMPLE FLIGHTS (no personal data, safe to keep in plain SQL) ----------
INSERT INTO flight (flight_number, airline, departure_airport, arrival_airport, departure_datetime, arrival_datetime, aircraft_type, available_seats, flight_status) VALUES
('PR101',  'Philippine Airlines',  'Manila (MNL)', 'Cebu (CEB)',       '2026-11-12 06:30:00', '2026-11-12 08:00:00', 'Airbus A321', 116, 'SCHEDULED'),
('5J563',  'Cebu Pacific',         'Manila (MNL)', 'Davao (DVO)',      '2026-11-12 09:15:00', '2026-11-12 11:30:00', 'Airbus A320', 148, 'SCHEDULED'),
('Z2201',  'AirAsia Philippines',  'Manila (MNL)', 'Kalibo (KLO)',     '2026-11-13 07:00:00', '2026-11-13 08:10:00', 'Airbus A320', 139, 'DELAYED'),
('PR2981', 'Philippine Airlines',  'Cebu (CEB)',   'Manila (MNL)',     '2026-11-14 14:00:00', '2026-11-14 15:30:00', 'Airbus A321', 108, 'SCHEDULED'),
('5J301',  'Cebu Pacific',         'Manila (MNL)', 'Iloilo (ILO)',     '2026-11-15 05:45:00', '2026-11-15 07:10:00', 'Airbus A320', 0,   'SCHEDULED'),
('PR505',  'Philippine Airlines',  'Manila (MNL)', 'Tokyo (NRT)',      '2026-12-05 08:00:00', '2026-12-05 13:30:00', 'Airbus A350', 198, 'SCHEDULED'),
('5J900',  'Cebu Pacific',         'Manila (MNL)', 'Singapore (SIN)',  '2026-11-08 10:00:00', '2026-11-08 13:50:00', 'Airbus A330', 0,   'ARRIVED'),
('Z2415',  'AirAsia Philippines',  'Cebu (CEB)',   'Manila (MNL)',     '2026-11-20 18:30:00', '2026-11-20 20:00:00', 'Airbus A320', 130, 'CANCELLED');
