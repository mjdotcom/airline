package airline.security;

import airline.Session;
import airline.dao.LogDAO;

/** Server-side permission check used by every DAO (the UI only hides buttons; this enforces it). */
public final class Guard {
    private Guard() {}
    public static void require(boolean allowed, String action) {
        if (!Session.isLoggedIn() || !allowed) {
            LogDAO.event("ACCESS_DENIED", action);
            throw new SecurityException("Your role is not allowed to: " + action);
        }
    }
}
