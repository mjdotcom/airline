package airline.ui;

import airline.Session;
import airline.dao.LogDAO;
import airline.dao.UserDAO;

import javax.swing.*;
import java.awt.*;
import java.awt.event.AWTEventListener;
import java.util.Arrays;

/** Main window: tabs are shown according to the signed-in role. Auto sign-out after 15 idle minutes. */
public class MainFrame extends JFrame {
    private static final int IDLE_MS = 15 * 60 * 1000;
    private final Timer idle = new Timer(IDLE_MS, e -> logout("SESSION_TIMEOUT", "Signed out after 15 minutes of inactivity."));
    private final AWTEventListener activity = ev -> idle.restart();

    public MainFrame() {
        super("Airline Ticketing System");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { logout("LOGOUT", null); System.exit(0); }
        });
        var u = Session.user();

        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(Ui.NAVY);
        JLabel title = new JLabel("  Airline Ticketing System");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        JLabel who = new JLabel(u.username() + "  (" + u.role() + ")  ");
        who.setForeground(Color.WHITE);
        JButton pw = new JButton("Change password"), out = new JButton("Sign out");
        pw.addActionListener(e -> changePassword());
        out.addActionListener(e -> logout("LOGOUT", null));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        right.setOpaque(false);
        right.add(who);
        right.add(pw);
        right.add(out);
        head.add(title, BorderLayout.WEST);
        head.add(right, BorderLayout.EAST);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Passengers", new PassengerPanel());
        tabs.addTab("Flights", new FlightPanel());
        tabs.addTab("Bookings", new BookingPanel());
        if (Session.canReport()) tabs.addTab("Sales report", new ReportPanel());
        if (Session.isAdmin()) {
            tabs.addTab("Staff accounts", new UserPanel());
            tabs.addTab("Logs", new LogPanel());
        }
        // data may have changed in another tab (e.g. a booking changes seats left): refresh on tab switch
        tabs.addChangeListener(e -> { if (tabs.getSelectedComponent() instanceof BasePanel b) b.reload(); });

        add(head, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        setSize(1100, 640);
        setLocationRelativeTo(null);

        idle.setRepeats(false);
        idle.start();
        Toolkit.getDefaultToolkit().addAWTEventListener(activity,
                AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK);
    }

    private void changePassword() {
        JPasswordField o = new JPasswordField(16), n = new JPasswordField(16);
        if (JOptionPane.showConfirmDialog(this, new Object[]{"Current password", o, "New password (10+ chars, Aa1)", n},
                "Change password", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        char[] a = o.getPassword(), b = n.getPassword();
        try {
            if (Ui.guarded(this, () -> UserDAO.changeOwnPassword(a, b))) Ui.info(this, "Password changed.");
        } finally { Arrays.fill(a, '\0'); Arrays.fill(b, '\0'); }
    }

    private void logout(String event, String message) {
        idle.stop();
        Toolkit.getDefaultToolkit().removeAWTEventListener(activity);
        LogDAO.event(event, null);
        Session.end();
        dispose();
        LoginFrame lf = new LoginFrame();
        lf.setVisible(true);
        if (message != null) Ui.info(lf, message);
    }
}
