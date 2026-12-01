package airline.ui;

import airline.Session;
import airline.dao.*;
import airline.model.Models.AppUser;

import javax.swing.*;
import java.time.LocalDate;

/** Admin only: manage staff accounts. Accounts are deactivated, never deleted (audit trail stays intact). */
class UserPanel extends BasePanel {
    UserPanel() {
        super("ID", "Username", "Role", "Active", "Expires");
        button(actions, "Add user", this::add);
        button(actions, "Activate / deactivate", this::toggle);
        button(actions, "Change role", this::role);
        button(actions, "Set expiry", this::expiry);
        button(actions, "Reset password", this::reset);
        button(actions, "Unlock", this::unlock);
        reload();
    }

    @Override void reload() {
        Ui.guarded(this, () -> {
            model.setRowCount(0);
            for (AppUser u : UserDAO.findAll())
                model.addRow(new Object[]{u.userId(), u.username(), u.role(), u.active() ? "yes" : "no",
                        u.accountExpires() == null ? "-" : u.accountExpires().toString()});
        });
    }

    private void add() {
        Ui.Form f = new Ui.Form(this, "Add staff account");
        JTextField name = f.add("Username", new JTextField(18));
        JPasswordField pw = f.add("Password (10+, Aa1)", new JPasswordField());
        JComboBox<String> role = f.add("Role", new JComboBox<>(UserDAO.ROLES.toArray(new String[0])));
        JTextField exp = f.add("Expires (optional, yyyy-mm-dd)", new JTextField());
        if (f.askUntilSaved(() -> {
            char[] p = pw.getPassword();
            try { UserDAO.create(name.getText().trim(), p, (String) role.getSelectedItem(), Ui.date(exp.getText(), "Expiry")); }
            finally { java.util.Arrays.fill(p, '\0'); }
        })) reload();
    }

    private AppUser sel() throws Exception {
        Object id = selected(0);
        if (id == null) return null;
        for (AppUser u : UserDAO.findAll()) if (u.userId() == (Integer) id) return u;
        return null;
    }

    private void toggle() throws Exception {
        AppUser u = sel();
        if (u == null) return;
        UserDAO.setActive(u.userId(), !u.active());
        reload();
    }

    private void role() throws Exception {
        AppUser u = sel();
        if (u == null) return;
        String r = (String) JOptionPane.showInputDialog(this, "New role for " + u.username(), "Change role",
                JOptionPane.QUESTION_MESSAGE, null, UserDAO.ROLES.toArray(), u.role());
        if (r == null) return;
        UserDAO.setRole(u.userId(), r);
        reload();
    }

    private void expiry() throws Exception {
        AppUser u = sel();
        if (u == null) return;
        String s = JOptionPane.showInputDialog(this, "Expiry date for " + u.username() + " (yyyy-mm-dd, blank = never):",
                u.accountExpires() == null ? "" : u.accountExpires().toString());
        if (s == null) return;
        LocalDate d = Ui.date(s, "Expiry");
        UserDAO.setExpiry(u.userId(), d);
        reload();
    }

    private void reset() throws Exception {
        AppUser u = sel();
        if (u == null) return;
        JPasswordField pw = new JPasswordField(18);
        if (JOptionPane.showConfirmDialog(this, new Object[]{"New password for " + u.username() + " (10+ chars, Aa1):", pw},
                "Reset password", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        char[] p = pw.getPassword();
        try { UserDAO.resetPassword(u.userId(), p); } finally { java.util.Arrays.fill(p, '\0'); }
        Ui.info(this, "Password changed.");
    }

    private void unlock() throws Exception {
        AppUser u = sel();
        if (u == null) return;
        UserDAO.unlock(u.userId());
        Ui.info(this, u.username() + " is unlocked.");
    }
}
