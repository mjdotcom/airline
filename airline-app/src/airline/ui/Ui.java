package airline.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Enumeration;

/** Look-and-feel, message boxes, parsing and reusable form/dialog helpers shared by all screens. */
public final class Ui {
    private Ui() {}
    public static final Color NAVY = new Color(0x1F3A5F), ACCENT = new Color(0x2E7DD1), LIGHT = new Color(0xF4F7FB);
    public static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @FunctionalInterface public interface Action { void run() throws Exception; }
    public record Choice(String key, String label) { @Override public String toString() { return label; } }

    public static void setup() {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) {}
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object k = keys.nextElement();
            if (UIManager.get(k) instanceof javax.swing.plaf.FontUIResource f)
                UIManager.put(k, new javax.swing.plaf.FontUIResource(f.getFamily(), f.getStyle(), 13));
        }
    }

    // ---------- messages ----------
    public static void warn(Component p, String msg) { JOptionPane.showMessageDialog(p, msg, "Please check", JOptionPane.WARNING_MESSAGE); }
    public static void info(Component p, String msg) { JOptionPane.showMessageDialog(p, msg, "Airline Ticketing", JOptionPane.INFORMATION_MESSAGE); }
    public static boolean confirm(Component p, String msg) {
        return JOptionPane.showConfirmDialog(p, msg, "Confirm", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    /** User-facing errors show their message; anything else is logged to stderr and shown generically. */
    public static void fail(Component p, Exception e) {
        if (e instanceof IllegalArgumentException || e instanceof SecurityException) { warn(p, e.getMessage()); return; }
        e.printStackTrace();
        JOptionPane.showMessageDialog(p, "Something went wrong. Please try again or contact the administrator.",
                "Error", JOptionPane.ERROR_MESSAGE);
    }

    /** Runs an action with a wait cursor and uniform error handling. */
    public static boolean guarded(Component p, Action a) {
        Window w = SwingUtilities.getWindowAncestor(p);
        if (w != null) w.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try { a.run(); return true; }
        catch (Exception e) { fail(p, e); return false; }
        finally { if (w != null) w.setCursor(Cursor.getDefaultCursor()); }
    }

    // ---------- parsing ----------
    public static LocalDate date(String s, String field) {
        if (s == null || s.isBlank()) return null;
        try { return LocalDate.parse(s.trim()); }
        catch (DateTimeParseException e) { throw new IllegalArgumentException(field + " must be a date like 2026-11-01."); }
    }
    public static LocalDateTime dateTime(String s, String field) {
        try { return LocalDateTime.parse(s.trim(), DT); }
        catch (Exception e) { throw new IllegalArgumentException(field + " must look like 2026-11-12 06:30."); }
    }
    public static int integer(String s, String field) {
        try { return Integer.parseInt(s.trim()); }
        catch (Exception e) { throw new IllegalArgumentException(field + " must be a whole number."); }
    }

    // ---------- tables ----------
    public static DefaultTableModel model(String... cols) {
        return new DefaultTableModel(cols, 0) { @Override public boolean isCellEditable(int r, int c) { return false; } };
    }
    public static JTable table(DefaultTableModel m) {
        JTable t = new JTable(m);
        t.setRowHeight(24);
        t.setAutoCreateRowSorter(true);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setFillsViewportHeight(true);
        t.setShowGrid(false);
        t.setIntercellSpacing(new Dimension(0, 0));
        t.getTableHeader().setBackground(NAVY);
        t.getTableHeader().setForeground(Color.WHITE);
        t.getTableHeader().setReorderingAllowed(false);
        t.setSelectionBackground(new Color(0xCFE3FA));
        t.setSelectionForeground(Color.BLACK);
        t.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable tb, Object v, boolean sel, boolean foc, int r, int c) {
                Component comp = super.getTableCellRendererComponent(tb, v, sel, foc, r, c);
                if (!sel) comp.setBackground(r % 2 == 0 ? Color.WHITE : LIGHT);
                return comp;
            }
        });
        return t;
    }

    /** Read-only details window: text on top, optional table underneath. */
    public static void details(Component parent, String title, String text, DefaultTableModel rows) {
        JDialog d = new JDialog(SwingUtilities.getWindowAncestor(parent), title, Dialog.ModalityType.APPLICATION_MODAL);
        JTextArea ta = new JTextArea(text);
        ta.setEditable(false);
        ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        ta.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        d.setLayout(new BorderLayout(0, 6));
        d.add(rows == null ? new JScrollPane(ta) : ta, BorderLayout.NORTH);
        if (rows != null) d.add(new JScrollPane(table(rows)), BorderLayout.CENTER);
        JButton close = new JButton("Close");
        close.addActionListener(e -> d.dispose());
        JPanel s = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        s.add(close);
        d.add(s, BorderLayout.SOUTH);
        d.setSize(rows == null ? 640 : 760, rows == null ? 360 : 480);
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }

    // ---------- form dialog ----------
    public static class Form extends JDialog {
        private final JPanel grid = new JPanel(new GridBagLayout());
        private int row;
        private boolean ok;

        public Form(Component parent, String title) {
            super(SwingUtilities.getWindowAncestor(parent), title, Dialog.ModalityType.APPLICATION_MODAL);
            grid.setBorder(BorderFactory.createEmptyBorder(14, 16, 6, 16));
            JButton save = new JButton("Save"), cancel = new JButton("Cancel");
            save.addActionListener(e -> { ok = true; setVisible(false); });
            cancel.addActionListener(e -> { ok = false; setVisible(false); });
            getRootPane().setDefaultButton(save);
            JPanel b = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            b.add(cancel);
            b.add(save);
            setLayout(new BorderLayout());
            add(grid, BorderLayout.CENTER);
            add(b, BorderLayout.SOUTH);
        }

        public <C extends JComponent> C add(String label, C c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = row++;
            g.insets = new Insets(4, 4, 4, 4);
            g.anchor = GridBagConstraints.WEST;
            g.gridx = 0;
            grid.add(new JLabel(label), g);
            g.gridx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.weightx = 1;
            grid.add(c, g);
            return c;
        }

        /** Shows the form; on Save runs 'save'. If the data is rejected the form re-opens with the same values. */
        public boolean askUntilSaved(Action save) {
            while (true) {
                pack();
                setMinimumSize(new Dimension(380, 0));
                setLocationRelativeTo(getOwner());
                ok = false;
                setVisible(true);
                if (!ok) { dispose(); return false; }
                try { save.run(); dispose(); return true; }
                catch (IllegalArgumentException | SecurityException e) { warn(this, e.getMessage()); }
                catch (Exception e) { fail(this, e); dispose(); return false; }
            }
        }
    }
}
