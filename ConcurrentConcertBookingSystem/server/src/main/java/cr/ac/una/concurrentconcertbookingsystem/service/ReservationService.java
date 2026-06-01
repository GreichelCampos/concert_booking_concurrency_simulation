package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.reflect.TypeToken;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.ReservationStatus;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Persistencia de reservas en JSON.
 * Aunque el control fuerte esta en ReservationManager, este servicio tambien
 * usa lock para proteger lecturas y escrituras directas del archivo.
 */
public class ReservationService {

    private static final Path RESERVATIONS_FILE = AppDataPaths.dataFile("reservations.json");
    private static final Type RESERVATION_LIST_TYPE = new TypeToken<List<Reservation>>() {
    }.getType();
    private static final ReentrantLock RESERVATION_LOCK = new ReentrantLock(true);

    private final File file = new File();

    public ReservationService() {
        ensureFileExists();
    }

    private void ensureFileExists() {
        RESERVATION_LOCK.lock();
        try {
            Files.createDirectories(RESERVATIONS_FILE.getParent());
            if (!file.exists(RESERVATIONS_FILE)) {
                file.save(RESERVATIONS_FILE, new ArrayList<Reservation>(), RESERVATION_LIST_TYPE);
            }
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("No se pudo preparar el archivo de reservas.", ex);
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public List<Reservation> findAll() {
        RESERVATION_LOCK.lock();
        try {
            // Siempre se asegura el archivo antes de leer para evitar nulls por
            // una primera ejecucion sin datos.
            ensureFileExistsInternal();
            List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
            return reservations != null ? reservations : new ArrayList<>();
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public void saveAll(List<Reservation> reservations) {
        RESERVATION_LOCK.lock();
        try {
            ensureFileExistsInternal();
            List<Reservation> activeReservations = reservations == null
                    ? new ArrayList<>()
                    : reservations.stream()
                            .filter(Reservation::isActive)
                            .collect(Collectors.toCollection(ArrayList::new));
            file.save(RESERVATIONS_FILE, activeReservations, RESERVATION_LIST_TYPE);
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public void save(Reservation reservation) {
        RESERVATION_LOCK.lock();
        try {
            ensureFileExistsInternal();
            List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
            if (reservations == null) {
                reservations = new ArrayList<>();
            }
            reservations.add(reservation);
            file.save(RESERVATIONS_FILE, reservations, RESERVATION_LIST_TYPE);
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public Optional<Reservation> findActiveReservationByUsername(String username) {
        RESERVATION_LOCK.lock();
        try {
            ensureFileExistsInternal();
            List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
            if (reservations == null) {
                return Optional.empty();
            }

            return reservations.stream()
                    .filter(r -> r.getUsername() != null && r.getUsername().equals(username))
                    .filter(r -> r.getStatus() == ReservationStatus.ACTIVE)
                    .findFirst();
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public Optional<Reservation> findById(String reservationId) {
        RESERVATION_LOCK.lock();
        try {
            ensureFileExistsInternal();
            List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
            if (reservations == null) {
                return Optional.empty();
            }

            return reservations.stream()
                    .filter(r -> r.getReservationId() != null && r.getReservationId().equals(reservationId))
                    .findFirst();
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public void updateReservationStatus(String reservationId, ReservationStatus newStatus) {
        RESERVATION_LOCK.lock();
        try {
            ensureFileExistsInternal();
            List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
            if (reservations == null) {
                reservations = new ArrayList<>();
            }

            for (Reservation reservation : reservations) {
                if (reservation.getReservationId() != null
                        && reservation.getReservationId().equals(reservationId)) {
                    reservation.setStatus(newStatus);
                    break;
                }
            }

            file.save(RESERVATIONS_FILE, reservations, RESERVATION_LIST_TYPE);
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    public void update(Reservation updatedReservation) {
        RESERVATION_LOCK.lock();
        try {
            ensureFileExistsInternal();
            List<Reservation> reservations = file.read(RESERVATIONS_FILE, RESERVATION_LIST_TYPE);
            if (reservations == null) {
                reservations = new ArrayList<>();
            }

            for (int index = 0; index < reservations.size(); index++) {
                Reservation current = reservations.get(index);

                if (current.getReservationId() != null
                        && current.getReservationId().equals(updatedReservation.getReservationId())) {
                    reservations.set(index, updatedReservation);
                    file.save(RESERVATIONS_FILE, reservations, RESERVATION_LIST_TYPE);
                    return;
                }
            }

            throw new IllegalStateException("No se encontro la reserva a actualizar.");
        } finally {
            RESERVATION_LOCK.unlock();
        }
    }

    private void ensureFileExistsInternal() {
        try {
            Files.createDirectories(RESERVATIONS_FILE.getParent());
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("No se pudo preparar el archivo de reservas.", ex);
        }

        if (!file.exists(RESERVATIONS_FILE)) {
            file.save(RESERVATIONS_FILE, new ArrayList<Reservation>(), RESERVATION_LIST_TYPE);
        }
    }
}
