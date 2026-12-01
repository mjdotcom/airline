package airline.ui;

import airline.Session;
import airline.dao.*;
import airline.model.Models.*;

import javax.swing.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

class FlightPanel extends BasePanel {
    private final JTextField date = field(10), arrival = field(12);
    private final JComboBox<String> status;

    FlightPanel() {
        super("Flight", "Airline", "From", "To", "Departure", "Arrival", "Aircraft", "Seats left", "Status");
        List<String> st = new ArrayList<>(List.of("(all)"));
        st.addAll(FlightDAO.STATUSES);
        status = new JComboBox<>(st.toArray(new String[0]));
        filters.add(new JLabel("Departure date:"));
        filters.add(date);
        filters.add(new JLabel("Arrival airport:"));
        filters.add(arrival);
        filters.add(new JLabel("Status:"));
        filters.add(status);
        button(filters, "Search", this::search);
        button(filters, "Show all", () -> { date.setText(""); arrival.setText(""); status.setSelectedIndex(0); search(); });
        if (Session.canWriteFlights()) {
            button(actions, "Add flight", () -> form(null));
            button(actions, "Edit", this::edit);
        }
        if (Session.canDelete()) button(actions, "Delete", this::delete);
        button(actions, "View with bookings", this::viewWithBookings);
        reload();
    }

    @Override void reload() { Ui.guarded(this, this::search); }

    private void search() throws Exception {
        LocalDate d = Ui.date(date.getText(), "Departure date");
        List<Flight> list = FlightDAO.search(d, arrival.getText(), all(status));
        model.setRowCount(0);
        for (Flight f : list)
            model.addRow(new Object[]{f.flightNumber(), f.airline(), f.departureAirport(), f.arrivalAirport(),
                    Ui.DT.format(f.departure()), Ui.DT.format(f.arrival()), f.aircraftType(), f.availableSeats(), f.flightStatus()});
        status(list.size() + " flight(s)");
    }

    private void edit() throws Exception {
        Object n = selected(0);
        if (n == null) return;
        Flight f = FlightDAO.findByNumber((String) n);
        if (f == null) { Ui.warn(this, "That flight no longer exists."); reload(); return; }
        form(f);
    }

    private void form(Flight src) {
        Ui.Form f = new Ui.Form(this, src == null ? "Add flight" : "Edit flight " + src.flightNumber());
        JTextField no = f.add("Flight number", new JTextField(src == null ? "" : src.flightNumber(), 18));
        no.setEditable(src == null);
        JTextField air = f.add("Airline", new JTextField(src == null ? "" : src.airline()));
        JTextField dep = f.add("Departure airport", new JTextField(src == null ? "" : src.departureAirport()));
        JTextField arr = f.add("Arrival airport", new JTextField(src == null ? "" : src.arrivalAirport()));
        JTextField dt1 = f.add("Departure (yyyy-mm-dd hh:mm)", new JTextField(src == null ? "" : Ui.DT.format(src.departure())));
        JTextField dt2 = f.add("Arrival (yyyy-mm-dd hh:mm)", new JTextField(src == null ? "" : Ui.DT.format(src.arrival())));
        JTextField ac = f.add("Aircraft type", new JTextField(src == null ? "" : src.aircraftType()));
        JTextField seats = f.add("Available seats", new JTextField(src == null ? "" : String.valueOf(src.availableSeats())));
        JComboBox<String> st = f.add("Status", new JComboBox<>(FlightDAO.STATUSES.toArray(new String[0])));
        if (src != null) st.setSelectedItem(src.flightStatus());
        if (f.askUntilSaved(() -> {
            Flight x = new Flight(no.getText().trim().toUpperCase(), air.getText(), dep.getText(), arr.getText(),
                    Ui.dateTime(dt1.getText(), "Departure"), Ui.dateTime(dt2.getText(), "Arrival"), ac.getText(),
                    Ui.integer(seats.getText(), "Available seats"), (String) st.getSelectedItem());
            if (src == null) FlightDAO.create(x); else FlightDAO.update(x);
        })) reload();
    }

    private void delete() throws Exception {
        Object n = selected(0);
        if (n == null || !Ui.confirm(this, "Delete flight " + n + "? This cannot be undone.")) return;
        FlightDAO.delete((String) n);
        reload();
    }

    private void viewWithBookings() throws Exception {
        Object n = selected(0);
        if (n == null) return;
        Flight f = FlightDAO.findByNumber((String) n);
        if (f == null) return;
        var rows = Ui.model("Booking", "Passenger", "Date", "Seat", "Class", "Status", "Fare");
        for (Booking b : BookingDAO.findByFlight(f.flightNumber()))
            rows.addRow(new Object[]{b.bookingId(), b.passengerId(), b.bookingDate(), b.seatNumber(), b.ticketClass(),
                    b.bookingStatus(), String.format("%,.2f", b.totalFare())});
        String text = String.format("Flight %s - %s%n%s -> %s%nDeparts %s   Arrives %s%nAircraft %s   Seats left %d   Status %s%n%nBookings: %d",
                f.flightNumber(), f.airline(), f.departureAirport(), f.arrivalAirport(), Ui.DT.format(f.departure()),
                Ui.DT.format(f.arrival()), f.aircraftType(), f.availableSeats(), f.flightStatus(), rows.getRowCount());
        Ui.details(this, "Flight and bookings", text, rows);
    }
}
