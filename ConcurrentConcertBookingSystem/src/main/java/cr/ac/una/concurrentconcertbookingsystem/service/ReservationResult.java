package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;

public record ReservationResult(boolean successful, String message, Reservation reservation) {

    public static ReservationResult success(String message, Reservation reservation) {
        return new ReservationResult(true, message, reservation == null ? null : reservation.copy());
    }

    public static ReservationResult failure(String message) {
        return new ReservationResult(false, message, null);
    }
}
