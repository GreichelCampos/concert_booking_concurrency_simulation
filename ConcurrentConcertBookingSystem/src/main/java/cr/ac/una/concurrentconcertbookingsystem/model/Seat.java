package cr.ac.una.concurrentconcertbookingsystem.model;

public class Seat {

    private int row;
    private int column;
    private SeatStatus status;

    public Seat() {
    }

    public Seat(int row, int column, SeatStatus status) {
        this.row = row;
        this.column = column;
        this.status = status;
    }

    public int getRow() {
        return row;
    }

    public int getColumn() {
        return column;
    }

    public SeatStatus getStatus() {
        return status;
    }
}
