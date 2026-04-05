package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.reflect.TypeToken;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.ReservationStatus;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ReservationService {

    private static final Path RESERVATIONS_FILE = Paths.get("reservations.json");
    private static final Type RESERVATION_LIST_TYPE = new TypeToken<List<Reservation>>() {}.getType();

    private final File file = new File();

    public ReservationService() {
        ensureFileExists();
    }

    private void ensureFileExists() {
        if (!file.exists(RESERVATIONS_FILE)) {
            file.save(RESERVATIONS_FILE, new ArrayList<Reservation>(), RESERVATION_LIST_TYPE);
        }
    }

    public List<Reservation> findAll() {
        ensureFileExists();
        List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
        return reservations != null ? reservations : new ArrayList<>();
    }

    public void saveAll(List<Reservation> reservations) {
        file.save(RESERVATIONS_FILE, reservations, RESERVATION_LIST_TYPE);
    }

    public void save(Reservation reservation) {
        List<Reservation> reservations = findAll();
        reservations.add(reservation);
        saveAll(reservations);
    }

    public Optional<Reservation> findActiveReservationByUsername(String username) {
        return findAll().stream()
                .filter(r -> r.getUsername() != null && r.getUsername().equals(username))
                .filter(r -> r.getStatus() == ReservationStatus.ACTIVE)
                .findFirst();
    }

    public Optional<Reservation> findById(String reservationId) {
        return findAll().stream()
                .filter(r -> r.getReservationId() != null && r.getReservationId().equals(reservationId))
                .findFirst();
    }

    public void updateReservationStatus(String reservationId, ReservationStatus newStatus) {
        List<Reservation> reservations = findAll();

        for (Reservation reservation : reservations) {
            if (reservation.getReservationId() != null
                    && reservation.getReservationId().equals(reservationId)) {
                reservation.setStatus(newStatus);
                break;
            }
        }

        saveAll(reservations);
    }

    public void update(Reservation updatedReservation) {
    List<Reservation> reservations = findAll();

    for (int i = 0; i < reservations.size(); i++) {
        Reservation current = reservations.get(i);

        if (current.getReservationId() != null
                && current.getReservationId().equals(updatedReservation.getReservationId())) {
            reservations.set(i, updatedReservation);
            saveAll(reservations);
            return;
        }
    }

    throw new IllegalStateException("No se encontró la reserva a actualizar.");
}
}