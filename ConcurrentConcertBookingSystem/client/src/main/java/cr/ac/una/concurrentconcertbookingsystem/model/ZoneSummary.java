package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;

/**
 * Resumen liviano de una zona para pantallas que solo ocupan contadores.
 */
public class ZoneSummary implements Serializable {

    private static final long serialVersionUID = 1L;

    private String name;
    private int availableSeats;
    private int reservedSeats;
    private int soldSeats;

    public ZoneSummary() {
    }

    public ZoneSummary(String name, int availableSeats, int reservedSeats, int soldSeats) {
        this.name = name;
        this.availableSeats = availableSeats;
        this.reservedSeats = reservedSeats;
        this.soldSeats = soldSeats;
    }

    public String getName() {
        return name;
    }

    public int getAvailableSeats() {
        return availableSeats;
    }

    public int getReservedSeats() {
        return reservedSeats;
    }

    public int getSoldSeats() {
        return soldSeats;
    }
}
