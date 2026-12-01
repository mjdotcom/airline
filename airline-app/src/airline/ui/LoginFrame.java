package airline.ui;

import airline.Session;
import airline.dao.UserDAO;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;

public class LoginFrame extends JFrame {
    private final JTextField user = new JTextField(18);
    private final JPasswordField pass = new JPasswordField(18);
    private final JLabel error = new JLabel(" ");

    public LoginFrame() {
        super("Airline Ticketing System - Sign in");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(Ui.NAVY);
        JLabel t = new JLabel("  Airline Ticketing System");
        t.setForeground(Color.WHITE);
        t.setFont(t.getFont().deriveFont(Font.BOLD, 20f));
        t.setBorder(BorderFactory.createEmptyBorder(16, 10, 16, 10));
        head.add(t);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(18, 24, 8, 24));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5);
        g.anchor = GridBagConstraints.WEST;
        g.gridx = 0; g.gridy = 0; form.add(new JLabel("Username"), g);
        g.gridx = 1; form.add(user, g);
        g.gridx = 0; g.gridy = 1; form.add(new JLabel("Password"), g);
        g.gridx = 1; form.add(pass, g);
        error.setForeground(new Color(0xB00020));
        g.gridx = 0; g.gridy = 2; g.gridwidth = 2; form.add(error, g);
        JButton login = new JButton("Sign in");
        login.setBackground(Ui.ACCENT);
        login.setForeground(Color.WHITE);
        login.addActionListener(e -> doLogin());
        getRootPane().setDefaultButton(login);
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 24, 10));
        south.add(login);
        add(head, BorderLayout.NORTH);
        add(form, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private void doLogin() {
        char[] pw = pass.getPassword();
        try {
            setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            Session.start(UserDAO.authenticate(user.getText().trim(), pw));
            new MainFrame().setVisible(true);
            dispose();
        } catch (IllegalArgumentException e) {
            error.setText(e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            error.setText("Cannot reach the database. Check the setup.");
        } finally {
            Arrays.fill(pw, '\0');
            pass.setText("");
            setCursor(Cursor.getDefaultCursor());
        }
    }
}
