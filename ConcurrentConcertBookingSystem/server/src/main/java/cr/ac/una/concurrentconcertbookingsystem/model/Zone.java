package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Representa una zona del concierto, por ejemplo VIP o General.
 * Tambien contiene los mecanismos de concurrencia propios de esa zona.
 */
public class Zone implements Serializable {

    private static final long serialVersionUID = 1L;

    private static final Pattern SEAT_ID_PATTERN = Pattern.compile("^([A-Z])(\\d+)$");

    private String name;
    private Seat[][] seatMatrix;
    private transient Semaphore availableSeatsSemaphore;
    private transient ReentrantLock zoneLock;

    public Zone() {
        initializeConcurrencyControl();
    }

    public Zone(String name, Seat[][] seatMatrix) {
        this.name = name;
        this.seatMatrix = seatMatrix;
        initializeConcurrencyControl();
    }

    public static Zone create(String name, int rows, int columns) {
        Seat[][] matrix = new Seat[rows][columns];

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                matrix[row][column] = new Seat(row, column, SeatStatus.AVAILABLE);
            }
        }

        return new Zone(name, matrix);
    }

    public final void initializeConcurrencyControl() {
        // Los atributos transient no se guardan en JSON/serializacion, por eso
        // se reconstruyen cuando la zona vuelve a cargarse.
        if (zoneLock == null) {
            zoneLock = new ReentrantLock(true);
        }

        if (seatMatrix != null) {
            for (Seat[] row : seatMatrix) {
                if (row == null) {
                    continue;
                }
                for (Seat seat : row) {
                    if (seat != null) {
                        seat.initializeConcurrencyControl();
                    }
                }
            }
        }

        if (availableSeatsSemaphore == null) {
            availableSeatsSemaphore = new Semaphore(countSeatsByStatus(SeatStatus.AVAILABLE), true);
        }
    }

    public void rebuildAvailabilitySemaphore() {
        // El semaforo refleja los asientos disponibles actuales, no solo el
        // tamano original de la zona.
        initializeConcurrencyControl();
        availableSeatsSemaphore = new Semaphore(countSeatsByStatus(SeatStatus.AVAILABLE), true);
    }

    public void lockZone() {
        initializeConcurrencyControl();
        zoneLock.lock();
    }

    public void unlockZone() {
        if (zoneLock != null && zoneLock.isHeldByCurrentThread()) {
            zoneLock.unlock();
        }
    }

    public boolean tryAcquireAvailableSeats(int seats, long timeout, TimeUnit timeUnit) throws InterruptedException {
        initializeConcurrencyControl();
        if (seats <= 0) {
            return true;
        }
        return availableSeatsSemaphore.tryAcquire(seats, timeout, timeUnit);
    }

    public void releaseAvailableSeats(int seats) {
        initializeConcurrencyControl();
        if (seats > 0) {
            availableSeatsSemaphore.release(seats);
        }
    }

    public int getSemaphoreAvailablePermits() {
        initializeConcurrencyControl();
        return availableSeatsSemaphore.availablePermits();
    }

    public boolean isAvailabilitySemaphoreConsistent() {
        initializeConcurrencyControl();
        return availableSeatsSemaphore.availablePermits() == countSeatsByStatus(SeatStatus.AVAILABLE);
    }

    public Seat findSeatById(String seatId) {
        SeatCoordinate coordinate = parseSeatId(seatId);

        if (seatMatrix == null
                || coordinate.row() < 0
                || coordinate.row() >= seatMatrix.length
                || seatMatrix[coordinate.row()] == null
                || coordinate.column() < 0
                || coordinate.column() >= seatMatrix[coordinate.row()].length) {
            throw new IllegalArgumentException("El asiento " + seatId + " no existe en la zona " + name + ".");
        }

        return seatMatrix[coordinate.row()][coordinate.column()];
    }

    public List<Seat> lockSeatsInOrder(List<String> seatIds) {
        // El orden por fila y columna hace que todos los hilos pidan locks en
        // la misma secuencia.
        List<Seat> orderedSeats = resolveSeatsInHierarchicalOrder(seatIds);

        for (Seat seat : orderedSeats) {
            seat.lock();
        }

        return orderedSeats;
    }

    public void unlockSeats(List<Seat> seats) {
        if (seats == null || seats.isEmpty()) {
            return;
        }

        for (int index = seats.size() - 1; index >= 0; index--) {
            seats.get(index).unlock();
        }
    }

    public List<String> normalizeSeatIds(List<String> seatIds) {
        // Se normaliza antes de operar para tratar "a1" y "A1" como el mismo
        // asiento y detectar duplicados en una misma solicitud.
        if (seatIds == null || seatIds.isEmpty()) {
            throw new IllegalArgumentException("Debe seleccionar al menos un asiento.");
        }

        Set<String> normalizedIds = new LinkedHashSet<>();

        for (String seatId : seatIds) {
            if (seatId == null || seatId.isBlank()) {
                throw new IllegalArgumentException("Se detecto un identificador de asiento vacio.");
            }
            normalizedIds.add(seatId.trim().toUpperCase(Locale.ROOT));
        }

        if (normalizedIds.size() != seatIds.size()) {
            throw new IllegalArgumentException("No se permiten asientos repetidos en la misma solicitud.");
        }

        return new ArrayList<>(normalizedIds);
    }

    public Zone copySnapshot() {
        // Las pantallas y los rollback trabajan con copias para no modificar
        // directamente la zona viva del servidor.
        if (seatMatrix == null) {
            return new Zone(name, null);
        }

        Seat[][] matrixCopy = new Seat[seatMatrix.length][];

        for (int row = 0; row < seatMatrix.length; row++) {
            if (seatMatrix[row] == null) {
                continue;
            }

            matrixCopy[row] = new Seat[seatMatrix[row].length];
            for (int column = 0; column < seatMatrix[row].length; column++) {
                Seat seat = seatMatrix[row][column];
                matrixCopy[row][column] = seat == null ? null : seat.copy();
            }
        }

        return new Zone(name, matrixCopy);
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

    private List<Seat> resolveSeatsInHierarchicalOrder(List<String> seatIds) {
        List<String> normalizedIds = normalizeSeatIds(seatIds);
        List<SeatCoordinate> coordinates = normalizedIds.stream()
                .map(this::parseSeatId)
                .sorted(Comparator.comparingInt(SeatCoordinate::row)
                        .thenComparingInt(SeatCoordinate::column))
                .toList();

        List<Seat> orderedSeats = new ArrayList<>(coordinates.size());
        for (SeatCoordinate coordinate : coordinates) {
            orderedSeats.add(findSeatById(coordinate.id()));
        }
        return orderedSeats;
    }

    private SeatCoordinate parseSeatId(String seatId) {
        String normalizedId = seatId == null ? "" : seatId.trim().toUpperCase(Locale.ROOT);
        Matcher matcher = SEAT_ID_PATTERN.matcher(normalizedId);

        if (!matcher.matches()) {
            throw new IllegalArgumentException("El asiento " + seatId + " tiene un formato invalido.");
        }

        int row = matcher.group(1).charAt(0) - 'A';
        int column = Integer.parseInt(matcher.group(2)) - 1;
        return new SeatCoordinate(normalizedId, row, column);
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

    private static class SeatCoordinate implements Serializable {

        private static final long serialVersionUID = 1L;

        private final String id;
        private final int row;
        private final int column;

        public SeatCoordinate(String id, int row, int column) {
            this.id = id;
            this.row = row;
            this.column = column;
        }

        public String id() {
            return id;
        }

        public int row() {
            return row;
        }

        public int column() {
            return column;
        }
    }
}
