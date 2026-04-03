package cr.ac.una.concurrentconcertbookingsystem.model;

public class Zone {

    private String name;
    private Seat[][] seatMatrix;

    public Zone() {
    }

    public Zone(String name, Seat[][] seatMatrix) {
        this.name = name;
        this.seatMatrix = seatMatrix;
    }

    public String getName() {
        return name;
    }

    public Seat[][] getSeatMatrix() {
        return seatMatrix;
    }

    public int getTotalSeats() {
        int totalSeats = 0;
        if (seatMatrix == null) {
            return totalSeats;
        }

        for (Seat[] row : seatMatrix) {
            if (row != null) {
                totalSeats += row.length;
            }
        }
        return totalSeats;
    }

    public int getReservedSeats() {
        return countSeatsByStatus(SeatStatus.RESERVED);
    }

    public int getSoldSeats() {
        return countSeatsByStatus(SeatStatus.SOLD);
    }

    public int getAvailableSeats() {
        return countSeatsByStatus(SeatStatus.AVAILABLE);
    }

    private int countSeatsByStatus(SeatStatus status) {
        int total = 0;
        if (seatMatrix == null) {
            return total;
        }

        for (Seat[] row : seatMatrix) {
            if (row == null) {
                continue;
            }
            for (Seat seat : row) {
                if (seat != null && seat.getStatus() == status) {
                    total++;
                }
            }
        }
        return total;
    }
}
