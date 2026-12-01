package airline;

import airline.security.Crypto;
import airline.ui.LoginFrame;
import airline.ui.Ui;

import javax.swing.*;

public class Main {
    public static void main(String[] args) {
        Ui.setup();
        SwingUtilities.invokeLater(() -> {
            try {
                Crypto.encrypt("selftest");            // fails fast if the keys are missing/invalid
                Db.get().close();                      // fails fast if the DB is unreachable
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null,
                        "Startup check failed:\n" + e.getMessage() + "\n\nSee README_SECURITY.md (environment variables).",
                        "Cannot start", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
            new LoginFrame().setVisible(true);
        });
    }
}
