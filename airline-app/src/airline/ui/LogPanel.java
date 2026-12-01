package airline.ui;

import airline.dao.LogDAO;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

/** Admin only: read-only view of the trigger-written audit_log and the app-written security_log. */
class LogPanel extends JPanel {
    private final DefaultTableModel audit = Ui.model("#", "Time", "Table", "Op", "Record", "Staff id", "DB user", "Old values", "New values");
    private final DefaultTableModel security = Ui.model("#", "Time", "Event", "User id", "Username", "Detail", "Session");

    LogPanel() {
        super(new BorderLayout());
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Audit log (data changes)", new JScrollPane(Ui.table(audit)));
        tabs.addTab("Security log (logins, lockouts, denials)", new JScrollPane(Ui.table(security)));
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> reload());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(refresh);
        top.add(new JLabel("Showing the latest 500 entries. These logs are append-only."));
        add(top, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        reload();
    }

    void reload() {
        Ui.guarded(this, () -> {
            audit.setRowCount(0);
            for (Object[] r : LogDAO.audit(500)) audit.addRow(r);
            security.setRowCount(0);
            for (Object[] r : LogDAO.security(500)) security.addRow(r);
        });
    }
}
