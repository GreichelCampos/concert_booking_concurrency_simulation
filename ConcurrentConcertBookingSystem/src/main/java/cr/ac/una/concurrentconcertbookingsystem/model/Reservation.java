package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Datos de una reserva temporal o finalizada.
 * Guarda el usuario, la zona, los asientos y los tiempos usados para validar
 * el vencimiento de la reserva.
 */
public class Reservation implements Serializable {

    private static final long serialVersionUID = 1L;

    private String reservationId;
    private String username;
    private String zoneName;
    private List<String> seats;
    private ReservationStatus status;
    private String createdAt;
    private String expiresAt;
    private long ttlMillis;

    public Reservation() {
        this.seats = new ArrayList<>();
    }

    public Reservation(String reservationId, String username, String zoneName,
            List<String> seats, ReservationStatus status,
            String createdAt, String expiresAt) {
        this(reservationId, username, zoneName, seats, status, createdAt, expiresAt, 0L);
    }

    public Reservation(String reservationId, String username, String zoneName,
            List<String> seats, ReservationStatus status,
            String createdAt, String expiresAt, long ttlMillis) {
        this.reservationId = reservationId;
        this.username = username;
        this.zoneName = zoneName;
        this.seats = seats == null ? new ArrayList<>() : new ArrayList<>(seats);
        this.status = status;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.ttlMillis = ttlMillis;
    }

    public Reservation(Reservation other) {
        this(
                other.getReservationId(),
                other.getUsername(),
                other.getZoneName(),
                other.getSeats(),
                other.getStatus(),
                other.getCreatedAt(),
                other.getExpiresAt(),
                other.getTtlMillis()
        );
    }

    public static Reservation temporary(String reservationId, String username, String zoneName,
            List<String> seats, long ttlMillis, Clock clock) {
        // La reserva nace activa y con una hora de expiracion calculada desde
        // el reloj recibido, lo que facilita las pruebas.
        Instant created = Instant.now(clock);
        Instant expiration = created.plusMillis(ttlMillis);
        return new Reservation(
                reservationId,
                username,
                zoneName,
                seats,
                ReservationStatus.ACTIVE,
                created.toString(),
                expiration.toString(),
                ttlMillis
        );
    }

    public Reservation copy() {
        return new Reservation(this);
    }

    public boolean isActive() {
        return status == ReservationStatus.ACTIVE;
    }

    public boolean hasExpired(Clock clock) {
        if (!isActive()) {
            return false;
        }
        return !Instant.now(clock).isBefore(getExpiresInstant());
    }

    public long remainingMillis(Clock clock) {
        return Math.max(0L, Duration.between(Instant.now(clock), getExpiresInstant()).toMillis());
    }

    public void normalizeTtl(long fallbackTtlMillis) {
        // Ayuda a cargar reservas viejas que no tengan TTL guardado.
        if (ttlMillis <= 0L) {
            ttlMillis = fallbackTtlMillis;
        }

        if ((expiresAt == null || expiresAt.isBlank()) && createdAt != null && !createdAt.isBlank()) {
            expiresAt = getCreatedInstant().plusMillis(ttlMillis).toString();
        }
    }

    public Instant getCreatedInstant() {
        return parseTimestamp(createdAt);
    }

    public Instant getExpiresInstant() {
        if (expiresAt != null && !expiresAt.isBlank()) {
            return parseTimestamp(expiresAt);
        }

        return getCreatedInstant().plusMillis(Math.max(0L, ttlMillis));
    }

    public String getReservationId() {
        return reservationId;
    }

    public void setReservationId(String reservationId) {
        this.reservationId = reservationId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getZoneName() {
        return zoneName;
    }

    public void setZoneName(String zoneName) {
        this.zoneName = zoneName;
    }

    public List<String> getSeats() {
        return seats == null ? new ArrayList<>() : new ArrayList<>(seats);
    }

    public void setSeats(List<String> seats) {
        this.seats = seats == null ? new ArrayList<>() : new ArrayList<>(seats);
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void setStatus(ReservationStatus status) {
        this.status = status;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(String expiresAt) {
        this.expiresAt = expiresAt;
    }

    public long getTtlMillis() {
        return ttlMillis;
    }

    public void setTtlMillis(long ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    private Instant parseTimestamp(String value) {
        if (value == null || value.isBlank()) {
            return Instant.now();
        }

        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            return LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toInstant();
        }
    }
}
