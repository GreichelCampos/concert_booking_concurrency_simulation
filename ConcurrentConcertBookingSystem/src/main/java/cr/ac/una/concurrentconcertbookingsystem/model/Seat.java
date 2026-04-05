package cr.ac.una.concurrentconcertbookingsystem.model;

public class Seat {

    private int row;
    private int column;
    private SeatStatus status;
    private String reservedBy;
    private String reservationId;
    private String updatedAt;

    public Seat() {
    }

    public Seat(int row, int column, SeatStatus status) {
        this.row = row;
        this.column = column;
        this.status = status;
        this.reservedBy = null;
        this.reservationId = null;
        this.updatedAt = null;
    }

    public Seat(int row, int column, SeatStatus status, String reservedBy, String reservationId, String updatedAt) {
        this.row = row;
        this.column = column;
        this.status = status;
        this.reservedBy = reservedBy;
        this.reservationId = reservationId;
        this.updatedAt = updatedAt;
    }

    public int getRow() {
        return row;
    }

    public void setRow(int row) {
        this.row = row;
    }

    public int getColumn() {
        return column;
    }

    public void setColumn(int column) {
        this.column = column;
    }

    public SeatStatus getStatus() {
        return status;
    }

    public void setStatus(SeatStatus status) {
        this.status = status;
    }

    public String getReservedBy() {
        return reservedBy;
    }

    public void setReservedBy(String reservedBy) {
        this.reservedBy = reservedBy;
    }

    public String getReservationId() {
        return reservationId;
    }

    public void setReservationId(String reservationId) {
        this.reservationId = reservationId;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}