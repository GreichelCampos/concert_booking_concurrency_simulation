package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;

/**
 * Resultado comun para reservar, comprar o cancelar.
 * Permite devolver mensaje y reserva sin lanzar excepciones hacia la interfaz.
 */
public class ReservationResult {

    private final boolean successful;
    private final String message;
    private final Reservation reservation;

    public ReservationResult(boolean successful, String message, Reservation reservation) {
        this.successful = successful;
        this.message = message;
        this.reservation = reservation;
    }

    public static ReservationResult success(String message, Reservation reservation) {
        return new ReservationResult(true, message, reservation == null ? null : reservation.copy());
    }

    public static ReservationResult failure(String message) {
        return new ReservationResult(false, message, null);
    }

    public boolean successful() {
        return this.successful;
    }

    public String message() {
        return this.message;
    }

    public Reservation reservation() {
        return this.reservation;
    }
}
