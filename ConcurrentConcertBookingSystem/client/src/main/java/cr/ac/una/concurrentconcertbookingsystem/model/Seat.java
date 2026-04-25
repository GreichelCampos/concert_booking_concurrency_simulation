package cr.ac.una.concurrentconcertbookingsystem.model;

import java.util.Objects;
import java.io.Serializable;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Modelo de un asiento individual.
 * Tiene su propio lock porque dos clientes pueden intentar cambiar el mismo
 * asiento al mismo tiempo durante una reserva o compra.
 */
public class Seat implements Serializable {

    private static final long serialVersionUID = 1L;

    private int row;
    private int column;
    private volatile SeatStatus status;
    private volatile String reservedBy;
    private volatile String reservationId;
    private volatile String updatedAt;
    private transient ReentrantLock seatLock;

    public Seat() {
        initializeConcurrencyControl();
    }

    public Seat(int row, int column, SeatStatus status) {
        this(row, column, status, null, null, null);
    }

    public Seat(int row, int column, SeatStatus status, String reservedBy, String reservationId, String updatedAt) {
        this.row = row;
        this.column = column;
        this.status = status;
        this.reservedBy = reservedBy;
        this.reservationId = reservationId;
        this.updatedAt = updatedAt;
        initializeConcurrencyControl();
    }

    public final void initializeConcurrencyControl() {
        if (seatLock == null) {
            seatLock = new ReentrantLock(true);
        }
    }

    public void lock() {
        initializeConcurrencyControl();
        seatLock.lock();
    }

    public void unlock() {
        if (seatLock != null && seatLock.isHeldByCurrentThread()) {
            seatLock.unlock();
        }
    }

    public boolean isAvailable() {
        lock();
        try {
            return status == SeatStatus.AVAILABLE;
        } finally {
            unlock();
        }
    }

    public boolean isReservedBy(String expectedReservationId) {
        lock();
        try {
            return status == SeatStatus.RESERVED && Objects.equals(reservationId, expectedReservationId);
        } finally {
            unlock();
        }
    }

    public boolean reserve(String username, String newReservationId, String timestamp) {
        lock();
        try {
            // La transicion valida es DISPONIBLE -> RESERVADO.
            if (status != SeatStatus.AVAILABLE) {
                return false;
            }

            status = SeatStatus.RESERVED;
            reservedBy = username;
            reservationId = newReservationId;
            updatedAt = timestamp;
            return true;
        } finally {
            unlock();
        }
    }

    public boolean confirmSale(String expectedReservationId, String timestamp) {
        lock();
        try {
            // Solo la reserva que posee el asiento puede convertirlo en vendido.
            if (status != SeatStatus.RESERVED || !Objects.equals(reservationId, expectedReservationId)) {
                return false;
            }

            status = SeatStatus.SOLD;
            updatedAt = timestamp;
            return true;
        } finally {
            unlock();
        }
    }

    public boolean releaseReservation(String expectedReservationId, String timestamp) {
        lock();
        try {
            // Liberar no debe afectar un asiento vendido ni una reserva ajena.
            if (status != SeatStatus.RESERVED) {
                return false;
            }

            if (expectedReservationId != null && !Objects.equals(reservationId, expectedReservationId)) {
                return false;
            }

            status = SeatStatus.AVAILABLE;
            reservedBy = null;
            reservationId = null;
            updatedAt = timestamp;
            return true;
        } finally {
            unlock();
        }
    }

    public String getSeatId() {
        return buildSeatId(row, column);
    }

    public SeatState snapshotState() {
        // El snapshot se toma con lock para que estado, usuario y reserva
        // correspondan al mismo momento.
        lock();
        try {
            return new SeatState(status, reservedBy, reservationId, updatedAt);
        } finally {
            unlock();
        }
    }

    public void restoreState(SeatState snapshot) {
        if (snapshot == null) {
            return;
        }

        lock();
        try {
            status = snapshot.status();
            reservedBy = snapshot.reservedBy();
            reservationId = snapshot.reservationId();
            updatedAt = snapshot.updatedAt();
        } finally {
            unlock();
        }
    }

    public Seat copy() {
        SeatState snapshot = snapshotState();
        return new Seat(row, column, snapshot.status(), snapshot.reservedBy(), snapshot.reservationId(), snapshot.updatedAt());
    }

    public static String buildSeatId(int row, int column) {
        char rowLetter = (char) ('A' + row);
        return rowLetter + String.valueOf(column + 1);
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
        lock();
        try {
            this.status = status;
        } finally {
            unlock();
        }
    }

    public String getReservedBy() {
        return reservedBy;
    }

    public void setReservedBy(String reservedBy) {
        lock();
        try {
            this.reservedBy = reservedBy;
        } finally {
            unlock();
        }
    }

    public String getReservationId() {
        return reservationId;
    }

    public void setReservationId(String reservationId) {
        lock();
        try {
            this.reservationId = reservationId;
        } finally {
            unlock();
        }
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        lock();
        try {
            this.updatedAt = updatedAt;
        } finally {
            unlock();
        }
    }

    public static class SeatState implements Serializable {

        private static final long serialVersionUID = 1L;

        private final SeatStatus status;
        private final String reservedBy;
        private final String reservationId;
        private final String updatedAt;

        public SeatState(SeatStatus status, String reservedBy, String reservationId, String updatedAt) {
            this.status = status;
            this.reservedBy = reservedBy;
            this.reservationId = reservationId;
            this.updatedAt = updatedAt;
        }

        public SeatStatus status() {
            return status;
        }

        public String reservedBy() {
            return reservedBy;
        }

        public String reservationId() {
            return reservationId;
        }

        public String updatedAt() {
            return updatedAt;
        }
    }
}
