package airline.ui;

import airline.dao.*;
import airline.model.Models.*;

import javax.swing.*;
import java.awt.*;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.List;

/** Section 4.0 - Sales Flight report: total sales (count + revenue) on a flight for a given day. */
class ReportPanel extends BasePanel {
    private final JComboBox<Ui.Choice> flight = new JComboBox<>();
    private final JTextField day = field(10);
    private final JCheckBox confirmedOnly = new JCheckBox("Confirmed bookings only", true);
    private final JLabel summary = new JLabel(" ");
    private SalesRow last;

    ReportPanel() {
        super("Flight", "Airline", "Date", "Total sales", "Total revenue");
        day.setText(LocalDate.now().toString());
        filters.add(new JLabel("Flight:"));
        filters.add(flight);
        filters.add(new JLabel("Day (booking date):"));
        filters.add(day);
        filters.add(confirmedOnly);
        button(filters, "Generate report", this::generate);
        button(actions, "Export CSV", this::export);
        summary.setFont(summary.getFont().deriveFont(Font.BOLD, 16f));
        summary.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        actions.add(summary);
        reload();
    }

    @Override void reload() {
        Ui.guarded(this, () -> {
            flight.removeAllItems();
            for (Flight f : FlightDAO.findAll())
                flight.addItem(new Ui.Choice(f.flightNumber(), f.flightNumber() + " - " + f.airline() + " (" + f.arrivalAirport() + ")"));
        });
    }

    private void generate() throws Exception {
        if (flight.getSelectedItem() == null) { Ui.warn(this, "There are no flights to report on."); return; }
        LocalDate d = Ui.date(day.getText(), "Day");
        if (d == null) throw new IllegalArgumentException("Enter the day to report on (yyyy-mm-dd).");
        String fn = ((Ui.Choice) flight.getSelectedItem()).key();
        last = ReportDAO.salesForFlight(fn, d, confirmedOnly.isSelected());
        List<SalesRow> all = ReportDAO.salesAllFlights(d, confirmedOnly.isSelected());
        model.setRowCount(0);
        model.addRow(row(last));
        for (SalesRow r : all) if (!r.flightNumber().equals(fn)) model.addRow(row(r));
        summary.setText(String.format("%s on %s:  %d sale(s),  revenue %,.2f", last.flightNumber(), d, last.totalSales(), last.revenue()));
        status("First row = selected flight. Other rows = every other flight that sold tickets that day.");
    }

    private static Object[] row(SalesRow r) {
        return new Object[]{r.flightNumber(), r.airline(), r.day(), r.totalSales(), String.format("%,.2f", r.revenue())};
    }

    private void export() throws Exception {
        if (model.getRowCount() == 0) { Ui.warn(this, "Generate a report first."); return; }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new java.io.File("sales_report_" + day.getText().trim() + ".csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(fc.getSelectedFile().toPath(), StandardCharsets.UTF_8))) {
            w.println("flight,airline,date,total_sales,total_revenue");
            for (int i = 0; i < model.getRowCount(); i++)
                w.printf("%s,\"%s\",%s,%s,%s%n", model.getValueAt(i, 0), model.getValueAt(i, 1), model.getValueAt(i, 2),
                        model.getValueAt(i, 3), String.valueOf(model.getValueAt(i, 4)).replace(",", ""));
        }
        Ui.info(this, "Saved.");
    }
}
