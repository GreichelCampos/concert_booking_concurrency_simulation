package cr.ac.una.concurrentconcertbookingsystem.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Datos que se pasan al comprobante despues de una compra exitosa.
 */
public class PurchaseTicketData {

    private final String username;
    private final String zoneName;
    private final List<String> seats;
    private final LocalDateTime purchasedAt;
    private final String motivationalMessage;

    public PurchaseTicketData(String username, String zoneName, List<String> seats,
            LocalDateTime purchasedAt, String motivationalMessage) {
        this.username = username;
        this.zoneName = zoneName;
        this.seats = seats == null ? new ArrayList<>() : new ArrayList<>(seats);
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

    public LocalDateTime getPurchasedAt() {
        return purchasedAt;
    }

    public String getMotivationalMessage() {
        return motivationalMessage;
    }
}
