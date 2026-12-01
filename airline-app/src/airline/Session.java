package airline;

import airline.model.Models.AppUser;
import java.security.SecureRandom;

/** The signed-in staff member and what their role may do (access control, REQ-02). */
public final class Session {
    private Session() {}
    private static AppUser user;
    private static String ref;

    public static void start(AppUser u) {
        user = u;
        byte[] b = new byte[6];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        ref = sb.toString();
    }
    public static void end() { user = null; ref = null; }
    public static boolean isLoggedIn() { return user != null; }
    public static AppUser user() { return user; }
    public static String ref() { return ref; }

    public static boolean isAdmin()      { return is("ADMIN"); }
    private static boolean is(String r)  { return user != null && user.role().equals(r); }
    public static boolean canWriteCore() { return is("ADMIN") || is("AGENT"); }   // passengers + bookings add/update
    public static boolean canDelete()    { return is("ADMIN"); }
    public static boolean canWriteFlights() { return is("ADMIN"); }
    public static boolean canReport()    { return is("ADMIN") || is("SALES"); }
    public static boolean canSeePII()    { return is("ADMIN") || is("AGENT"); }    // SALES sees masked data
}
