package cr.ac.una.concurrentconcertbookingsystem.model;

/**
 * Estados posibles de una reserva.
 */
public enum ReservationStatus {
    ACTIVE,      // Reserva activa.
    PURCHASED,   // Reserva comprada.
    CANCELLED,   // Reserva cancelada.
    EXPIRED      // Reserva vencida.
}
