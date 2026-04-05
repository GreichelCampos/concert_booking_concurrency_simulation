/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package cr.ac.una.concurrentconcertbookingsystem.model;
import java.util.List;

/**
 *
 * @author USUARIO UNA PZ
 */
public class Reservation {
     private String reservationId;
    private String username;
    private String zoneName;
    private List<String> seats;
    private ReservationStatus status;
    private String createdAt;
    private String expiresAt;

    public Reservation() {
    }

    public Reservation(String reservationId, String username, String zoneName,
                       List<String> seats, ReservationStatus status,
                       String createdAt, String expiresAt) {
        this.reservationId = reservationId;
        this.username = username;
        this.zoneName = zoneName;
        this.seats = seats;
        this.status = status;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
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
        return seats;
    }

    public void setSeats(List<String> seats) {
        this.seats = seats;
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
    
}
