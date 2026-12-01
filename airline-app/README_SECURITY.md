# Airline Ticketing System - Java app (Swing + JDBC)

## 1. Requirements
- JDK 17+ (built and checked on 21)
- MySQL 8
- MySQL Connector/J jar -> put it in `lib/` (e.g. `lib/mysql-connector-j-9.x.x.jar`)

## 2. Database
1. Run `airline_ticketing.sql` as root (creates schema, triggers, sample flights).
2. Create the app account (it is **not** created by `airline_db_user.sql`):
   `CREATE USER 'airline_app'@'localhost' IDENTIFIED BY '<long-random-password>';`
   (add `REQUIRE SSL` only if TLS is configured on your server)
3. Run `airline_db_user.sql` (grants only).

## 3. Keys and environment variables (never commit these)
```
java -cp out airline.tools.Bootstrap genkeys      # prints AIRLINE_ENC_KEY and AIRLINE_HMAC_KEY, creates ./keys
```
| Variable | Meaning |
|---|---|
| `AIRLINE_DB_PASSWORD` | password of `airline_app` (required) |
| `AIRLINE_DB_URL` | default `jdbc:mysql://localhost:3306/airline_ticketing` |
| `AIRLINE_DB_USER` | default `airline_app` |
| `AIRLINE_ENC_KEY`, `AIRLINE_HMAC_KEY` | Base64 32-byte keys (field encryption, blind indexes) |
| `AIRLINE_SIGN_KEY`, `AIRLINE_VERIFY_KEY` | optional paths of the receipt keys (default `keys/...`) |
| `AIRLINE_BOOTSTRAP_PASSWORD` | optional: one password for the 3 sample staff accounts |

**Losing the encryption keys makes passenger data unreadable.** Back them up separately from the database.

## 4. Build, seed, run
```
./build.sh            # Windows: build.bat
java -cp "out:lib/*" airline.tools.Bootstrap     # once: staff accounts + sample passengers/bookings
java -cp "out:lib/*" airline.Main                # (Windows: use ; instead of :)
```
Bootstrap prints the generated passwords for `admin`, `sales1`, `agent1` once.

## 5. Roles
| | ADMIN | AGENT | SALES |
|---|---|---|---|
| Passengers / Bookings: view | yes | yes | yes (personal data masked) |
| Passengers / Bookings: add, edit, cancel | yes | yes | no |
| Delete passengers, flights, bookings | yes | no | no |
| Flights: add, edit | yes | no | no |
| Sales report | yes | no | yes |
| Staff accounts, audit/security logs | yes | no | no |

Permissions are enforced in the DAO layer (`Guard`), not just by hiding buttons; refused attempts are written to `security_log`.

## 6. How the pieces map to the SQL
- Passenger contact/email/DOB/passport are AES-256-GCM encrypted; `passport_idx`/`dob_idx` are HMAC blind indexes (`PassengerDAO.findByDobAndStatus`).
- `Db.get()` opens a fresh connection per operation and sets `@app_user_id`, so the audit triggers name the right staff member (no pooling = no leakage).
- **Seats:** `BookingDAO` decrements `available_seats` on book, restores it on cancel/delete/move, in one transaction with row locks. A booking holds a seat while CONFIRMED or PENDING. **Do not add an SQL trigger that also restores seats.**
- Passwords: PBKDF2-HMAC-SHA256, 600k iterations; 5 failed logins lock the account for 15 minutes; 15 idle minutes sign the user out.
- A signed receipt (ECDSA P-256) is issued when a booking becomes CONFIRMED; Bookings > "Receipt / verify" re-checks the signature.

## 7. Tests
Offline checks (crypto, signing, validation) pass. Everything that talks to MySQL has to be run against your database.
