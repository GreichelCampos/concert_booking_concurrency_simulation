package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    private Map<String, List<String>> seatsByZone;
    private ReservationStatus status;
    private String createdAt;
    private String expiresAt;
    private long ttlMillis;

    public Reservation() {
        this.seats = new ArrayList<>();
        this.seatsByZone = new LinkedHashMap<>();
    }

    public Reservation(String reservationId, String username, String zoneName,
            List<String> seats, ReservationStatus status,
            String createdAt, String expiresAt) {
        this(reservationId, username, zoneName, seats, status, createdAt, expiresAt, 0L);
    }

    public Reservation(String reservationId, String username, String zoneName,
            List<String> seats, ReservationStatus status,
            String createdAt, String expiresAt, long ttlMillis) {
        this(reservationId, username, zoneName, seats, null, status, createdAt, expiresAt, ttlMillis);
    }

    public Reservation(String reservationId, String username, String zoneName,
            List<String> seats, Map<String, List<String>> seatsByZone, ReservationStatus status,
            String createdAt, String expiresAt, long ttlMillis) {
        this.reservationId = reservationId;
        this.username = username;
        this.zoneName = zoneName;
        this.seats = seats == null ? new ArrayList<>() : new ArrayList<>(seats);
        this.seatsByZone = deepCopySeatsByZone(seatsByZone);
        this.status = status;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.ttlMillis = ttlMillis;
        normalizeSeatSelections();
    }

    public Reservation(Reservation other) {
        this(
                other.getReservationId(),
                other.getUsername(),
                other.getZoneName(),
                other.getSeats(),
                other.getSeatsByZone(),
                other.getStatus(),
                other.getCreatedAt(),
                other.getExpiresAt(),
                other.getTtlMillis()
        );
    }

    public static Reservation temporary(String reservationId, String username, String zoneName,
            List<String> seats, long ttlMillis, Clock clock) {
        Map<String, List<String>> seatsByZone = new LinkedHashMap<>();
        seatsByZone.put(zoneName, seats == null ? List.of() : new ArrayList<>(seats));
        return temporary(reservationId, username, seatsByZone, ttlMillis, clock);
    }

    public static Reservation temporary(String reservationId, String username,
            Map<String, List<String>> seatsByZone, long ttlMillis, Clock clock) {
        // La reserva nace activa y con una hora de expiracion calculada desde
        // el reloj recibido, lo que facilita las pruebas.
        Instant created = Instant.now(clock);
        Instant expiration = created.plusMillis(ttlMillis);
        return new Reservation(
                reservationId,
                username,
                summarizeZones(seatsByZone),
                flattenSeats(seatsByZone),
                seatsByZone,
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

        normalizeSeatSelections();

        if ((expiresAt == null || expiresAt.isBlank()) && createdAt != null && !createdAt.isBlank()) {
            expiresAt = getCreatedInstant().plusMillis(ttlMillis).toString();
        }
    }

    public void restartTtl(Clock clock) {
        restartTtl(ttlMillis, clock);
    }

    public void restartTtl(long newTtlMillis, Clock clock) {
        if (newTtlMillis > 0L) {
            ttlMillis = newTtlMillis;
        }

        if (ttlMillis <= 0L) {
            return;
        }

        expiresAt = Instant.now(clock).plusMillis(ttlMillis).toString();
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
        normalizeSeatSelections();
        return zoneName;
    }

    public void setZoneName(String zoneName) {
        this.zoneName = zoneName;
    }

    public List<String> getSeats() {
        normalizeSeatSelections();
        return seats == null ? new ArrayList<>() : new ArrayList<>(seats);
    }

    public void setSeats(List<String> seats) {
        this.seats = seats == null ? new ArrayList<>() : new ArrayList<>(seats);
        normalizeSeatSelections();
    }

    public Map<String, List<String>> getSeatsByZone() {
        normalizeSeatSelections();
        return deepCopySeatsByZone(seatsByZone);
    }

    public void setSeatsByZone(Map<String, List<String>> seatsByZone) {
        this.seatsByZone = deepCopySeatsByZone(seatsByZone);
        normalizeSeatSelections();
    }

    public List<String> getSeatsForZone(String zoneName) {
        normalizeSeatSelections();
        return new ArrayList<>(seatsByZone.getOrDefault(zoneName, List.of()));
    }

    public boolean hasSeat(String zoneName, String seatId) {
        normalizeSeatSelections();
        return seatsByZone.getOrDefault(zoneName, List.of()).contains(seatId);
    }

    public boolean addSeat(String zoneName, String seatId) {
        normalizeSeatSelections();
        if (zoneName == null || zoneName.isBlank() || seatId == null || seatId.isBlank()) {
            return false;
        }

        List<String> zoneSeats = seatsByZone.computeIfAbsent(zoneName, key -> new ArrayList<>());
        if (zoneSeats.contains(seatId)) {
            return false;
        }

        zoneSeats.add(seatId);
        seats = flattenSeats(seatsByZone);
        this.zoneName = summarizeZones(seatsByZone);
        return true;
    }

    public boolean removeSeat(String zoneName, String seatId) {
        normalizeSeatSelections();
        List<String> zoneSeats = seatsByZone.get(zoneName);
        if (zoneSeats == null || !zoneSeats.remove(seatId)) {
            return false;
        }

        if (zoneSeats.isEmpty()) {
            seatsByZone.remove(zoneName);
        }

        seats = flattenSeats(seatsByZone);
        this.zoneName = summarizeZones(seatsByZone);
        return true;
    }

    public int getTotalSeatCount() {
        normalizeSeatSelections();
        return seats.stream().mapToInt(seat -> 1).sum();
    }

    public boolean hasAnySeatSelected() {
        return getTotalSeatCount() > 0;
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

    private void normalizeSeatSelections() {
        if ((seatsByZone == null || seatsByZone.isEmpty())
                && zoneName != null && !zoneName.isBlank()
                && seats != null && !seats.isEmpty()) {
            seatsByZone = new LinkedHashMap<>();
            seatsByZone.put(zoneName, new ArrayList<>(seats));
        } else if (seatsByZone == null) {
            seatsByZone = new LinkedHashMap<>();
        }

        seatsByZone = deepCopySeatsByZone(seatsByZone);
        seats = flattenSeats(seatsByZone.isEmpty() ? buildLegacySeatMap() : seatsByZone);
        zoneName = summarizeZones(seatsByZone.isEmpty() ? buildLegacySeatMap() : seatsByZone);
    }

    private Map<String, List<String>> buildLegacySeatMap() {
        Map<String, List<String>> legacySeats = new LinkedHashMap<>();
        if (zoneName != null && !zoneName.isBlank() && seats != null && !seats.isEmpty()) {
            legacySeats.put(zoneName, new ArrayList<>(seats));
        }
        return legacySeats;
    }

    private static Map<String, List<String>> deepCopySeatsByZone(Map<String, List<String>> original) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (original == null) {
            return copy;
        }

        for (Map.Entry<String, List<String>> entry : original.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank()) {
                continue;
            }
            copy.put(entry.getKey(), entry.getValue() == null ? new ArrayList<>() : new ArrayList<>(entry.getValue()));
        }
        return copy;
    }

    private static List<String> flattenSeats(Map<String, List<String>> seatsByZone) {
        List<String> flatSeats = new ArrayList<>();
        if (seatsByZone == null) {
            return flatSeats;
        }

        for (List<String> zoneSeats : seatsByZone.values()) {
            if (zoneSeats != null) {
                flatSeats.addAll(zoneSeats);
            }
        }
        return flatSeats;
    }

    private static String summarizeZones(Map<String, List<String>> seatsByZone) {
        if (seatsByZone == null || seatsByZone.isEmpty()) {
            return null;
        }

        List<String> zones = new ArrayList<>(seatsByZone.keySet());
        return zones.size() == 1 ? zones.get(0) : String.join(", ", zones);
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
