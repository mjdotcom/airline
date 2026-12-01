package airline.security;

/** Display masking for staff who are not allowed to see full personal data (data minimisation). */
public final class Mask {
    private Mask() {}
    public static String tail(String s, int keep) {
        if (s == null || s.isEmpty()) return "";
        int k = Math.min(keep, s.length() / 2);
        return "*".repeat(s.length() - k) + s.substring(s.length() - k);
    }
    public static String email(String e) {
        int at = e == null ? -1 : e.indexOf('@');
        return at < 1 ? "****" : e.charAt(0) + "***" + e.substring(at);
    }
}
