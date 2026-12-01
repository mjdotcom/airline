package airline.ui;

import airline.Session;
import airline.dao.*;
import airline.model.Models.*;

import javax.swing.*;
import java.time.LocalDate;
import java.util.List;

class PassengerPanel extends BasePanel {
    private final JTextField dob = field(10);
    private final JComboBox<String> status = combo("(all)", "ACTIVE", "INACTIVE");

    PassengerPanel() {
        super("ID", "Last name", "Contact", "Email", "Date of birth", "Passport", "Status");
        filters.add(new JLabel("Date of birth (yyyy-mm-dd):"));
        filters.add(dob);
        filters.add(new JLabel("Status:"));
        filters.add(status);
        button(filters, "Search", this::search);
        button(filters, "Show all", () -> { dob.setText(""); status.setSelectedIndex(0); search(); });
        if (Session.canWriteCore()) {
            button(actions, "Add passenger", this::add);
            button(actions, "Edit", this::edit);
        }
        if (Session.canDelete()) button(actions, "Delete", this::delete);
        button(actions, "View with bookings", this::viewWithBookings);
        if (!Session.canSeePII()) status("Your role sees masked personal data (contact, email, passport, birth date).");
        reload();
    }

    @Override void reload() { Ui.guarded(this, this::search); }

    private void search() throws Exception {
        LocalDate d = Ui.date(dob.getText(), "Date of birth");
        fill(PassengerDAO.findByDobAndStatus(d, all(status)));
    }

    private void fill(List<Passenger> list) {
        model.setRowCount(0);
        for (Passenger p : list)
            model.addRow(new Object[]{p.passengerId(), p.lastName(), p.contactNumber(), p.email(),
                    p.dateOfBirth() == null ? "****" : p.dateOfBirth().toString(), p.passportNumber(), p.status()});
        status(list.size() + " passenger(s)");
    }

    private void add() { form(null); }

    private void edit() throws Exception {
        Object id = selected(0);
        if (id == null) return;
        Passenger p = PassengerDAO.findById((Integer) id);
        if (p == null) { Ui.warn(this, "That passenger no longer exists."); reload(); return; }
        form(p);
    }

    private void form(Passenger src) {
        Ui.Form f = new Ui.Form(this, src == null ? "Add passenger" : "Edit passenger #" + src.passengerId());
        JTextField name = f.add("Last name", new JTextField(src == null ? "" : src.lastName(), 22));
        JTextField phone = f.add("Contact number", new JTextField(src == null ? "" : src.contactNumber()));
        JTextField email = f.add("Email", new JTextField(src == null ? "" : src.email()));
        JTextField dobF = f.add("Date of birth (yyyy-mm-dd)", new JTextField(src == null || src.dateOfBirth() == null ? "" : src.dateOfBirth().toString()));
        JTextField pass = f.add("Passport number", new JTextField(src == null ? "" : src.passportNumber()));
        JComboBox<String> st = f.add("Status", new JComboBox<>(new String[]{"ACTIVE", "INACTIVE"}));
        if (src != null) st.setSelectedItem(src.status());
        if (f.askUntilSaved(() -> {
            Passenger p = new Passenger(src == null ? 0 : src.passengerId(), name.getText(), phone.getText(), email.getText(),
                    Ui.date(dobF.getText(), "Date of birth"), pass.getText(), (String) st.getSelectedItem());
            if (src == null) PassengerDAO.create(p); else PassengerDAO.update(p);
        })) reload();
    }

    private void delete() throws Exception {
        Object id = selected(0);
        if (id == null) return;
        if (!Ui.confirm(this, "Delete passenger #" + id + "? This cannot be undone.")) return;
        PassengerDAO.delete((Integer) id);
        reload();
    }

    private void viewWithBookings() throws Exception {
        Object id = selected(0);
        if (id == null) return;
        Passenger p = PassengerDAO.findById((Integer) id);
        if (p == null) return;
        var rows = Ui.model("Booking", "Flight", "Date", "Seat", "Class", "Status", "Fare");
        for (Booking b : BookingDAO.findByPassenger(p.passengerId()))
            rows.addRow(new Object[]{b.bookingId(), b.flightNumber(), b.bookingDate(), b.seatNumber(), b.ticketClass(),
                    b.bookingStatus(), String.format("%,.2f", b.totalFare())});
        String text = String.format("Passenger #%d%nLast name : %s%nContact   : %s%nEmail     : %s%nBirth date: %s%nPassport  : %s%nStatus    : %s%n%nBookings: %d",
                p.passengerId(), p.lastName(), p.contactNumber(), p.email(),
                p.dateOfBirth() == null ? "****" : p.dateOfBirth(), p.passportNumber(), p.status(), rows.getRowCount());
        Ui.details(this, "Passenger and bookings", text, rows);
    }
}
