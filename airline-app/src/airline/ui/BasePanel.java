package airline.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

/** Common layout: filter bar, action buttons, sortable table and a status line. */
abstract class BasePanel extends JPanel {
    protected final DefaultTableModel model;
    protected final JTable table;
    protected final JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
    protected final JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
    private final JLabel status = new JLabel(" ");

    BasePanel(String... cols) {
        super(new BorderLayout());
        model = Ui.model(cols);
        table = Ui.table(model);
        JPanel north = new JPanel();
        north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
        north.add(filters);
        north.add(actions);
        add(north, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        add(status, BorderLayout.SOUTH);
        setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
    }

    protected JButton button(JPanel where, String text, Ui.Action a) {
        JButton b = new JButton(text);
        b.addActionListener(e -> Ui.guarded(this, a));
        where.add(b);
        return b;
    }

    protected void status(String s) { status.setText(s); }

    /** Value of column 'col' in the selected row, or null (and a hint) if nothing is selected. */
    protected Object selected(int col) {
        int r = table.getSelectedRow();
        if (r < 0) { Ui.warn(this, "Select a row in the table first."); return null; }
        return model.getValueAt(table.convertRowIndexToModel(r), col);
    }

    protected static JTextField field(int cols) { return new JTextField(cols); }
    protected static JComboBox<String> combo(String... items) { return new JComboBox<>(items); }
    protected static String all(JComboBox<String> c) { String s = (String) c.getSelectedItem(); return "(all)".equals(s) ? null : s; }

    abstract void reload();
}
