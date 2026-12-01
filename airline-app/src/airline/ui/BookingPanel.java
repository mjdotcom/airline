package airline.ui;

import airline.Session;
import airline.dao.*;
import airline.model.Models.*;

import javax.swing.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

class BookingPanel extends BasePanel {
    private final JTextField date = field(10);
    private final JComboBox<String> cls, status;

    BookingPanel() {
        super("ID", "Passenger", "Flight", "Booked on", "Seat", "Class", "Status", "Total fare");
        cls = new JComboBox<>(with(BookingDAO.CLASSES));
        status = new JComboBox<>(with(BookingDAO.STATUSES));
        filters.add(new JLabel("Booking date:"));
        filters.add(date);
        filters.add(new JLabel("Class:"));
        filters.add(cls);
        filters.add(new JLabel("Status:"));
        filters.add(status);
        button(filters, "Search", this::search);
        button(filters, "Show all", () -> { date.setText(""); cls.setSelectedIndex(0); status.setSelectedIndex(0); search(); });
        if (Session.canWriteCore()) {
            button(actions, "New booking", () -> form(null));
            button(actions, "Edit", this::edit);
            button(actions, "Cancel booking", this::cancelBooking);
        }
        if (Session.canDelete()) button(actions, "Delete", this::delete);
        button(actions, "View details", this::details);
        button(actions, "Receipt / verify", this::receipt);
        reload();
    }

    private static String[] with(List<String> items) {
        List<String> l = new ArrayList<>(List.of("(all)"));
        l.addAll(items);
        return l.toArray(new String[0]);
    }

    @Override void reload() { Ui.guarded(this, this::search); }

    private void search() throws Exception {
        List<Booking> list = BookingDAO.search(Ui.date(date.getText(), "Booking date"), all(cls), all(status));
        model.setRowCount(0);
        for (Booking b : list)
            model.addRow(new Object[]{b.bookingId(), b.passengerId(), b.flightNumber(), b.bookingDate(), b.seatNumber(),
                    b.ticketClass(), b.bookingStatus(), String.format("%,.2f", b.totalFare())});
        status(list.size() + " booking(s)");
    }

    private Booking selectedBooking() throws Exception {
        Object id = selected(0);
        if (id == null) return null;
        Booking b = BookingDAO.findById((Integer) id);
        if (b == null) { Ui.warn(this, "That booking no longer exists."); reload(); }
        return b;
    }

    private void edit() throws Exception { Booking b = selectedBooking(); if (b != null) form(b); }

    private void cancelBooking() throws Exception {
        Booking b = selectedBooking();
        if (b == null) return;
        if (b.bookingStatus().equals("CANCELLED")) { Ui.info(this, "This booking is already cancelled."); return; }
        if (!Ui.confirm(this, "Cancel booking #" + b.bookingId() + "? The seat will be released.")) return;
        BookingDAO.update(new Booking(b.bookingId(), b.passengerId(), b.flightNumber(), b.bookingDate(), b.seatNumber(),
                b.ticketClass(), "CANCELLED", b.totalFare()));
        reload();
    }

    private void delete() throws Exception {
        Booking b = selectedBooking();
        if (b == null || !Ui.confirm(this, "Delete booking #" + b.bookingId() + "? Prefer 'Cancel booking' to keep history.")) return;
        BookingDAO.delete(b.bookingId());
        reload();
    }

    private void form(Booking src) throws Exception {
        Ui.Form f = new Ui.Form(this, src == null ? "New booking" : "Edit booking #" + src.bookingId());
        JComboBox<Ui.Choice> pax = new JComboBox<>();
        for (Passenger p : PassengerDAO.findAll()) pax.addItem(new Ui.Choice(String.valueOf(p.passengerId()),
                "#" + p.passengerId() + " - " + p.lastName() + ("INACTIVE".equals(p.status()) ? " (inactive)" : "")));
        JComboBox<Ui.Choice> fl = new JComboBox<>();
        for (Flight x : FlightDAO.findAll()) fl.addItem(new Ui.Choice(x.flightNumber(), x.flightNumber() + "  " +
                x.departureAirport() + " -> " + x.arrivalAirport() + "  [" + x.flightStatus() + ", " + x.availableSeats() + " seats]"));
        if (src != null) { select(pax, String.valueOf(src.passengerId())); select(fl, src.flightNumber()); }
        f.add("Passenger", pax);
        f.add("Flight", fl);
        JTextField bd = f.add("Booking date (yyyy-mm-dd)", new JTextField((src == null ? LocalDate.now() : src.bookingDate()).toString(), 18));
        JTextField seat = f.add("Seat (e.g. 12A)", new JTextField(src == null ? "" : src.seatNumber()));
        JComboBox<String> tc = f.add("Ticket class", new JComboBox<>(BookingDAO.CLASSES.toArray(new String[0])));
        JComboBox<String> bs = f.add("Booking status", new JComboBox<>(BookingDAO.STATUSES.toArray(new String[0])));
        JTextField fare = f.add("Total fare", new JTextField(src == null ? "" : src.totalFare().toPlainString()));
        if (src != null) { tc.setSelectedItem(src.ticketClass()); bs.setSelectedItem(src.bookingStatus()); }
        if (f.askUntilSaved(() -> {
            if (pax.getSelectedItem() == null || fl.getSelectedItem() == null)
                throw new IllegalArgumentException("Choose a passenger and a flight (add them first if the lists are empty).");
            BigDecimal amt;
            try { amt = new BigDecimal(fare.getText().trim()).setScale(2, java.math.RoundingMode.HALF_UP); }
            catch (Exception e) { throw new IllegalArgumentException("Total fare must be a number like 4500.00."); }
            LocalDate d = Ui.date(bd.getText(), "Booking date");
            Booking b = new Booking(src == null ? 0 : src.bookingId(), Integer.parseInt(((Ui.Choice) pax.getSelectedItem()).key()),
                    ((Ui.Choice) fl.getSelectedItem()).key(), d, seat.getText(), (String) tc.getSelectedItem(),
                    (String) bs.getSelectedItem(), amt);
            if (src == null) BookingDAO.create(b); else BookingDAO.update(b);
        })) reload();
    }

    private static void select(JComboBox<Ui.Choice> box, String key) {
        for (int i = 0; i < box.getItemCount(); i++) if (box.getItemAt(i).key().equals(key)) { box.setSelectedIndex(i); return; }
    }

    private void details() throws Exception {
        Object id = selected(0);
        if (id == null) return;
        BookingDAO.Detail d = BookingDAO.findDetail((Integer) id);
        if (d == null) return;
        Booking b = d.booking();
        Flight f = d.flight();
        String text = String.format("""
                Booking #%d   [%s]
                Booked on : %s   Seat %s   Class %s   Fare %,.2f

                PASSENGER #%d
                Last name : %s
                Contact   : %s
                Email     : %s
                Passport  : %s

                FLIGHT %s - %s
                Route     : %s -> %s
                Departure : %s
                Arrival   : %s
                Status    : %s
                """, b.bookingId(), b.bookingStatus(), b.bookingDate(), b.seatNumber(), b.ticketClass(), b.totalFare(),
                b.passengerId(), d.lastName(), d.contact(), d.email(), d.passport(),
                f.flightNumber(), f.airline(), f.departureAirport(), f.arrivalAirport(),
                Ui.DT.format(f.departure()), Ui.DT.format(f.arrival()), f.flightStatus());
        Ui.details(this, "Booking details", text, null);
    }

    private void receipt() throws Exception {
        Object id = selected(0);
        if (id == null) return;
        Receipt r = ReceiptDAO.findByBooking((Integer) id);
        if (r == null) { Ui.info(this, "No receipt yet. A signed receipt is issued when a booking is CONFIRMED."); return; }
        boolean ok = ReceiptDAO.verify(r);
        String text = String.format("Receipt %s%nIssued : %s (staff id %d)%n%nSigned data:%n%s%n%nSignature (ECDSA P-256):%n%s%n%nVerification: %s",
                r.receiptNo(), Ui.DT.format(r.issuedAt()), r.issuedBy(), r.payload().replace(";", "\n  "), r.signature(),
                ok ? "VALID - this receipt is authentic and unchanged." : "INVALID - receipt was altered or the key does not match!");
        Ui.details(this, "Receipt", text, null);
    }
}
