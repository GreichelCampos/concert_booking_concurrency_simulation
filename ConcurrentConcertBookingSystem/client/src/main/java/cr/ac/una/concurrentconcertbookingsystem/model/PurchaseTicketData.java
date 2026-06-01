package cr.ac.una.concurrentconcertbookingsystem.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Datos que se pasan al comprobante despues de una compra exitosa.
 */
public class PurchaseTicketData {

    private final String username;
    private final String zoneName;
    private final List<String> seats;
    private final Map<String, List<String>> seatsByZone;
    private final LocalDateTime purchasedAt;
    private final String motivationalMessage;

    public PurchaseTicketData(String username, String zoneName, List<String> seats,
            LocalDateTime purchasedAt, String motivationalMessage) {
        this(username, zoneName, seats, null, purchasedAt, motivationalMessage);
    }

    public PurchaseTicketData(String username, String zoneName, List<String> seats,
            Map<String, List<String>> seatsByZone, LocalDateTime purchasedAt, String motivationalMessage) {
        this.username = username;
        this.zoneName = zoneName;
        this.seats = seats == null ? new ArrayList<>() : new ArrayList<>(seats);
        this.seatsByZone = copySeatsByZone(seatsByZone);
        this.purchasedAt = purchasedAt;
        this.motivationalMessage = motivationalMessage;
    }

    public String getUsername() {
        return username;
    }

    public String getZoneName() {
        return zoneName;
    }

    public List<String> getSeats() {
        return new ArrayList<>(seats);
    }

    public Map<String, List<String>> getSeatsByZone() {
        return copySeatsByZone(seatsByZone);
    }

    public LocalDateTime getPurchasedAt() {
        return purchasedAt;
    }

    public String getMotivationalMessage() {
        return motivationalMessage;
    }

    private Map<String, List<String>> copySeatsByZone(Map<String, List<String>> original) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (original == null) {
            return copy;
        }

        for (Map.Entry<String, List<String>> entry : original.entrySet()) {
            copy.put(entry.getKey(), entry.getValue() == null ? new ArrayList<>() : new ArrayList<>(entry.getValue()));
        }
        return copy;
    }
}
