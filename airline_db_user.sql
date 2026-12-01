-- =====================================================================
-- Least-privilege database account for the application (MCO3)
-- Run as a MySQL admin AFTER airline_ticketing.sql.
--
-- [SEC] REQ-02 | C-02 / C-04 | RI-04, RI-06 | OWASP A01 Broken Access Control, A05 Misconfiguration
-- The app must NOT connect as root. This account can only do what the application needs:
--   * read/write the business tables
--   * read, add and deactivate staff accounts (no DELETE)
--   * append to security_log and receipt (no UPDATE/DELETE)
--   * only READ audit_log (the triggers write it, the app cannot forge or change it)
--   * no DROP / ALTER / CREATE / TRIGGER / FILE / GRANT
-- =====================================================================

-- 1) Create the account yourself with a long random password (do NOT commit that password):
--      CREATE USER 'airline_app'@'localhost' IDENTIFIED BY '<long-random-password>' REQUIRE SSL;
--    Then put the same value in the AIRLINE_DB_PASSWORD environment variable.

-- 2) Privileges
GRANT SELECT, INSERT, UPDATE, DELETE ON airline_ticketing.passenger    TO 'airline_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON airline_ticketing.flight       TO 'airline_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON airline_ticketing.booking      TO 'airline_app'@'localhost';
GRANT SELECT, INSERT, UPDATE         ON airline_ticketing.app_user     TO 'airline_app'@'localhost';
GRANT SELECT, INSERT                 ON airline_ticketing.security_log TO 'airline_app'@'localhost';
GRANT SELECT, INSERT                 ON airline_ticketing.receipt      TO 'airline_app'@'localhost';
GRANT SELECT                         ON airline_ticketing.audit_log    TO 'airline_app'@'localhost';
FLUSH PRIVILEGES;
