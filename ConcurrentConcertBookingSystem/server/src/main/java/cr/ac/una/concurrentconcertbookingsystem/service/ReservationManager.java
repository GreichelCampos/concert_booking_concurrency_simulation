package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.ReservationStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Controla las reservas del concierto y coordina la concurrencia principal.
 * Aqui se combinan semaforos, locks por zona/asiento y persistencia para que
 * varios clientes puedan competir por entradas sin dejar estados inconsistentes.
 */
public class ReservationManager implements AutoCloseable {

    private static final long DEFAULT_TTL_MILLIS = TimeUnit.MINUTES.toMillis(2);
    private static final long DEFAULT_SEMAPHORE_TIMEOUT_MILLIS = 300L;

    private static final class Holder {

        private static final ReservationManager INSTANCE = new ReservationManager(
                new ZoneFileService(),
                new ReservationService(),
                ConcurrentLog.getInstance(),
                Clock.systemDefaultZone(),
                DEFAULT_TTL_MILLIS
        );
    }

    private final Map<String, Zone> zonesByKey = new HashMap<>();
    private final Map<String, Reservation> reservationsById = new HashMap<>();
    private final Map<String, ScheduledFuture<?>> expirationTasks = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock reservationTableLock = new ReentrantReadWriteLock(true);
    private final ScheduledExecutorService ttlScheduler;
    private final AtomicLong reservationSequence = new AtomicLong();
    private final ZoneFileService zoneFileService;
    private final ReservationService reservationService;
    private final ConcurrentLog concurrentLog;
    private final Clock clock;
    private final long defaultTtlMillis;
    private final boolean persistenceEnabled;

    public static ReservationManager getInstance() {
        return Holder.INSTANCE;
    }

    public ReservationManager(Collection<Zone> zones, Collection<Reservation> reservations,
            ConcurrentLog concurrentLog, long defaultTtlMillis) {
        this(null, null, concurrentLog, Clock.systemDefaultZone(), defaultTtlMillis, false, zones, reservations);
    }

    private ReservationManager(ZoneFileService zoneFileService, ReservationService reservationService,
            ConcurrentLog concurrentLog, Clock clock, long defaultTtlMillis) {
        this(zoneFileService, reservationService, concurrentLog, clock, defaultTtlMillis, true,
                zoneFileService.getZones(), reservationService.findAll());
    }

    private ReservationManager(ZoneFileService zoneFileService, ReservationService reservationService,
            ConcurrentLog concurrentLog, Clock clock, long defaultTtlMillis, boolean persistenceEnabled,
            Collection<Zone> zones, Collection<Reservation> reservations) {
        this.zoneFileService = zoneFileService;
        this.reservationService = reservationService;
        this.concurrentLog = concurrentLog == null ? ConcurrentLog.inMemory() : concurrentLog;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
        this.defaultTtlMillis = defaultTtlMillis <= 0L ? DEFAULT_TTL_MILLIS : defaultTtlMillis;
        this.persistenceEnabled = persistenceEnabled;
        this.ttlScheduler = Executors.newSingleThreadScheduledExecutor(createTtlThreadFactory());

        loadZones(zones);
        loadReservations(reservations);
        restoreActiveReservations();
    }

    public ReservationResult reserveSeats(String username, String zoneName, List<String> seatIds) {
        return reserveSeats(username, zoneName, seatIds, defaultTtlMillis);
    }

    public ReservationResult reserveSeats(String username, String zoneName, List<String> seatIds, long ttlMillis) {
        if (username == null || username.isBlank()) {
            return ReservationResult.failure("Debe indicar el usuario de la reserva.");
        }

        if (ttlMillis <= 0L) {
            return ReservationResult.failure("El TTL debe ser mayor que cero.");
        }

        Zone zone = resolveZone(zoneName);
        if (zone == null) {
            return ReservationResult.failure("La zona seleccionada no existe.");
        }

        List<String> normalizedSeatIds;
        try {
            normalizedSeatIds = zone.normalizeSeatIds(seatIds);
        } catch (IllegalArgumentException ex) {
            return ReservationResult.failure(ex.getMessage());
        }

        // Primero se apartan permisos del semaforo de la zona. Si no hay cupo,
        // la solicitud falla antes de bloquear asientos concretos.
        boolean releasePermitsOnExit = false;
        if (!tryAcquirePermits(zone, normalizedSeatIds.size())) {
            return ReservationResult.failure("No hay suficientes asientos disponibles en la zona.");
        }

        releasePermitsOnExit = true;
        zone.lockZone();
        List<Seat> lockedSeats = List.of();

        try {

            // Los asientos se bloquean siempre en orden fijo para evitar
            // interbloqueos cuando dos clientes piden grupos parecidos.
            lockedSeats = zone.lockSeatsInOrder(normalizedSeatIds);
            ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
            writeLock.lock();

            try {
                if (findActiveReservationByUsernameUnsafe(username).isPresent()) {
                    return ReservationResult.failure("El usuario ya tiene una reserva activa.");
                }

                List<String> unavailableSeatIds = new ArrayList<>();
                for (Seat seat : lockedSeats) {
                    if (!seat.isAvailable()) {
                        unavailableSeatIds.add(seat.getSeatId());
                    }
                }

                if (!unavailableSeatIds.isEmpty()) {
                    return ReservationResult.failure(buildUnavailableSeatsMessage(unavailableSeatIds));
                }

                // Se guarda una copia antes de cambiar estado. Si falla el
                // guardado o la reserva, se puede regresar al punto anterior.
                Zone previousZoneSnapshot = zone.copySnapshot();
                List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();
                Reservation reservation = Reservation.temporary(
                        nextReservationId(),
                        username,
                        zone.getName(),
                        normalizedSeatIds,
                        ttlMillis,
                        clock
                );

                try {
                    String timestamp = now();
                    for (Seat seat : lockedSeats) {
                        if (!seat.reserve(username, reservation.getReservationId(), timestamp)) {
                            throw new IllegalStateException("No fue posible reservar el asiento " + seat.getSeatId() + ".");
                        }
                    }

                    reservationsById.put(reservation.getReservationId(), reservation);
                    persistCurrentState(zone);
                    scheduleExpiration(reservation);

                    releasePermitsOnExit = false;
                    concurrentLog.append("Reserva creada: usuario=" + username
                            + ", zona=" + zone.getName()
                            + ", asientos=" + normalizedSeatIds
                            + ", reserva=" + reservation.getReservationId() + ".");
                    return ReservationResult.success("Asientos reservados correctamente.", reservation);
                } catch (RuntimeException ex) {
                    rollbackTransaction(zone, previousZoneSnapshot, previousReservationSnapshot);
                    releasePermitsOnExit = false;
                    return ReservationResult.failure(resolveMessage(ex, "No fue posible completar la reserva."));
                }
            } finally {
                writeLock.unlock();
            }
        } finally {
            zone.unlockSeats(lockedSeats);
            zone.unlockZone();
            if (releasePermitsOnExit) {
                zone.releaseAvailableSeats(normalizedSeatIds.size());
            }
        }
    }

    public ReservationResult confirmPurchase(String reservationId, String username) {
        if (reservationId == null || reservationId.isBlank()) {
            return ReservationResult.failure("No hay una reserva activa para confirmar.");
        }

        Reservation snapshot = findReservationById(reservationId).orElse(null);
        if (snapshot == null) {
            return ReservationResult.failure("La reserva indicada no existe.");
        }

        Zone zone = resolveZone(snapshot.getZoneName());
        if (zone == null) {
            return ReservationResult.failure("La zona asociada a la reserva no existe.");
        }

        zone.lockZone();
        List<Seat> lockedSeats = List.of();

        try {
            lockedSeats = zone.lockSeatsInOrder(snapshot.getSeats());
            ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
            writeLock.lock();

            try {
                Reservation current = reservationsById.get(reservationId);
                if (current == null) {
                    return ReservationResult.failure("La reserva indicada no existe.");
                }

                if (username != null && !username.isBlank() && !username.equals(current.getUsername())) {
                    return ReservationResult.failure("La reserva no pertenece al usuario actual.");
                }

                if (current.getStatus() != ReservationStatus.ACTIVE) {
                    return ReservationResult.failure(resolveInactiveReservationMessage(current.getStatus()));
                }

                // Aunque la pantalla muestre tiempo disponible, el servidor
                // vuelve a validar el vencimiento antes de vender.
                if (current.hasExpired(clock)) {
                    expireReservationUnderCurrentLocks(zone, lockedSeats, current);
                    return ReservationResult.failure("La reserva expiro antes de confirmar la compra.");
                }

                for (Seat seat : lockedSeats) {
                    if (!seat.isReservedBy(current.getReservationId())) {
                        return ReservationResult.failure("El asiento " + seat.getSeatId() + " ya no pertenece a la reserva activa.");
                    }
                }

                Zone previousZoneSnapshot = zone.copySnapshot();
                List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

                try {
                    String timestamp = now();
                    for (Seat seat : lockedSeats) {
                        if (!seat.confirmSale(current.getReservationId(), timestamp)) {
                            throw new IllegalStateException("No fue posible vender el asiento " + seat.getSeatId() + ".");
                        }
                    }

                    current.setStatus(ReservationStatus.PURCHASED);
                    persistCurrentState(zone);
                    cancelScheduledExpiration(current.getReservationId());

                    concurrentLog.append("Compra confirmada: usuario=" + current.getUsername()
                            + ", zona=" + current.getZoneName()
                            + ", asientos=" + current.getSeats()
                            + ", reserva=" + current.getReservationId() + ".");
                    return ReservationResult.success("Compra realizada con exito.", current);
                } catch (RuntimeException ex) {
                    rollbackTransaction(zone, previousZoneSnapshot, previousReservationSnapshot);
                    return ReservationResult.failure(resolveMessage(ex, "No fue posible confirmar la compra."));
                }
            } finally {
                writeLock.unlock();
            }
        } finally {
            zone.unlockSeats(lockedSeats);
            zone.unlockZone();
        }
    }

    public ReservationResult cancelReservation(String reservationId, String username) {
        return releaseReservation(reservationId, username, ReservationStatus.CANCELLED, false);
    }

    public void releaseExpiredReservations() {
        List<Reservation> activeReservations = getActiveReservationsSnapshot();
        for (Reservation reservation : activeReservations) {
            if (reservation.hasExpired(clock)) {
                releaseReservation(reservation.getReservationId(), reservation.getUsername(), ReservationStatus.EXPIRED, true);
            }
        }
    }

    public Optional<Reservation> findActiveReservationByUsername(String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }

        ReentrantReadWriteLock.ReadLock readLock = reservationTableLock.readLock();
        readLock.lock();
        try {
            return findActiveReservationByUsernameUnsafe(username).map(Reservation::copy);
        } finally {
            readLock.unlock();
        }
    }

    public Optional<Reservation> findReservationById(String reservationId) {
        if (reservationId == null || reservationId.isBlank()) {
            return Optional.empty();
        }

        ReentrantReadWriteLock.ReadLock readLock = reservationTableLock.readLock();
        readLock.lock();
        try {
            Reservation reservation = reservationsById.get(reservationId);
            return reservation == null ? Optional.empty() : Optional.of(reservation.copy());
        } finally {
            readLock.unlock();
        }
    }

    public Optional<Zone> getZoneSnapshot(String zoneName) {
        Zone zone = resolveZone(zoneName);
        if (zone == null) {
            return Optional.empty();
        }

        zone.lockZone();
        try {
            return Optional.of(zone.copySnapshot());
        } finally {
            zone.unlockZone();
        }
    }

    public List<Zone> getZoneSnapshots() {
        List<Zone> zones = new ArrayList<>();
        for (Zone zone : zonesByKey.values()) {
            zone.lockZone();
            try {
                zones.add(zone.copySnapshot());
            } finally {
                zone.unlockZone();
            }
        }
        zones.sort(Comparator.comparing(Zone::getName));
        return zones;
    }

    @Override
    public void close() {
        expirationTasks.values().forEach(task -> task.cancel(true));
        expirationTasks.clear();
        ttlScheduler.shutdownNow();
    }

    private ReservationResult releaseReservation(String reservationId, String username,
            ReservationStatus targetStatus, boolean allowOnlyExpired) {
        if (reservationId == null || reservationId.isBlank()) {
            return ReservationResult.failure("No hay una reserva activa para procesar.");
        }

        Reservation snapshot = findReservationById(reservationId).orElse(null);
        if (snapshot == null) {
            return ReservationResult.failure("La reserva indicada no existe.");
        }

        Zone zone = resolveZone(snapshot.getZoneName());
        if (zone == null) {
            return ReservationResult.failure("La zona asociada a la reserva no existe.");
        }

        zone.lockZone();
        List<Seat> lockedSeats = List.of();

        try {
            lockedSeats = zone.lockSeatsInOrder(snapshot.getSeats());
            ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
            writeLock.lock();

            try {
                Reservation current = reservationsById.get(reservationId);
                if (current == null) {
                    return ReservationResult.failure("La reserva indicada no existe.");
                }

                if (username != null && !username.isBlank() && !username.equals(current.getUsername())) {
                    return ReservationResult.failure("La reserva no pertenece al usuario actual.");
                }

                if (current.getStatus() != ReservationStatus.ACTIVE) {
                    return ReservationResult.failure(resolveInactiveReservationMessage(current.getStatus()));
                }

                // El mismo flujo sirve para cancelar manualmente y para liberar
                // reservas que vencieron por TTL.
                boolean reservationExpired = current.hasExpired(clock);
                if (allowOnlyExpired && !reservationExpired) {
                    return ReservationResult.failure("La reserva aun no ha expirado.");
                }

                ReservationStatus finalStatus = targetStatus;
                String successMessage = targetStatus == ReservationStatus.CANCELLED
                        ? "Reserva cancelada correctamente."
                        : "La reserva expiro y los asientos fueron liberados.";

                if (!allowOnlyExpired && reservationExpired) {
                    finalStatus = ReservationStatus.EXPIRED;
                    successMessage = "La reserva ya habia expirado y los asientos fueron liberados.";
                }

                return releaseReservationUnderCurrentLocks(zone, lockedSeats, current, finalStatus, successMessage);
            } finally {
                writeLock.unlock();
            }
        } finally {
            zone.unlockSeats(lockedSeats);
            zone.unlockZone();
        }
    }

    private ReservationResult releaseReservationUnderCurrentLocks(Zone zone, List<Seat> lockedSeats,
            Reservation reservation, ReservationStatus newStatus, String successMessage) {
        Zone previousZoneSnapshot = zone.copySnapshot();
        List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

        try {
            String timestamp = now();
            int releasedSeats = 0;

            for (Seat seat : lockedSeats) {
                if (seat.releaseReservation(reservation.getReservationId(), timestamp)) {
                    releasedSeats++;
                }
            }

            reservation.setStatus(newStatus);
            if (reservation.getExpiresAt() == null || reservation.getExpiresAt().isBlank()) {
                reservation.setExpiresAt(timestamp);
            }

            zone.releaseAvailableSeats(releasedSeats);
            persistCurrentState(zone);
            cancelScheduledExpiration(reservation.getReservationId());

            concurrentLog.append(buildReleaseLogMessage(reservation, newStatus));
            return ReservationResult.success(successMessage, reservation);
        } catch (RuntimeException ex) {
            rollbackTransaction(zone, previousZoneSnapshot, previousReservationSnapshot);
            return ReservationResult.failure(resolveMessage(ex, "No fue posible liberar la reserva."));
        }
    }

    private void expireReservationUnderCurrentLocks(Zone zone, List<Seat> lockedSeats, Reservation reservation) {
        releaseReservationUnderCurrentLocks(
                zone,
                lockedSeats,
                reservation,
                ReservationStatus.EXPIRED,
                "La reserva expiro y los asientos fueron liberados."
        );
    }

    private void loadZones(Collection<Zone> zones) {
        for (Zone zone : zones) {
            Zone runtimeZone = zone.copySnapshot();
            runtimeZone.initializeConcurrencyControl();
            runtimeZone.rebuildAvailabilitySemaphore();
            zonesByKey.put(normalizeZoneKey(runtimeZone.getName()), runtimeZone);
        }
    }

    private void loadReservations(Collection<Reservation> reservations) {
        ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
        writeLock.lock();
        try {
            for (Reservation reservation : reservations) {
                Reservation runtimeReservation = reservation.copy();
                runtimeReservation.normalizeTtl(defaultTtlMillis);
                reservationsById.put(runtimeReservation.getReservationId(), runtimeReservation);
            }
        } finally {
            writeLock.unlock();
        }
    }

    private void restoreActiveReservations() {
        // Al iniciar el servidor se revisan reservas guardadas para reactivar
        // sus temporizadores o liberarlas si ya vencieron.
        List<Reservation> activeReservations = getActiveReservationsSnapshot();
        for (Reservation reservation : activeReservations) {
            if (reservation.hasExpired(clock)) {
                releaseReservation(reservation.getReservationId(), reservation.getUsername(), ReservationStatus.EXPIRED, true);
            } else {
                scheduleExpiration(reservation);
            }
        }
    }

    private boolean tryAcquirePermits(Zone zone, int seats) {
        try {
            return zone.tryAcquireAvailableSeats(seats, DEFAULT_SEMAPHORE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Optional<Reservation> findActiveReservationByUsernameUnsafe(String username) {
        return reservationsById.values().stream()
                .filter(Reservation::isActive)
                .filter(reservation -> username.equals(reservation.getUsername()))
                .findFirst();
    }

    private List<Reservation> getActiveReservationsSnapshot() {
        ReentrantReadWriteLock.ReadLock readLock = reservationTableLock.readLock();
        readLock.lock();
        try {
            return reservationsById.values().stream()
                    .filter(Reservation::isActive)
                    .map(Reservation::copy)
                    .toList();
        } finally {
            readLock.unlock();
        }
    }

    private List<Reservation> snapshotReservationsUnsafe() {
        return reservationsById.values().stream()
                .map(Reservation::copy)
                .sorted(Comparator.comparing(Reservation::getReservationId))
                .toList();
    }

    private void persistCurrentState(Zone updatedZone) {
        if (!persistenceEnabled) {
            return;
        }

        // La zona y la tabla de reservas se guardan juntas desde la perspectiva
        // del administrador, por eso el rollback conserva ambos snapshots.
        zoneFileService.saveZone(updatedZone);
        reservationService.saveAll(snapshotReservationsUnsafe());
    }

    private void rollbackTransaction(Zone zone, Zone previousZoneSnapshot, List<Reservation> previousReservations) {
        restoreZoneState(zone, previousZoneSnapshot);

        reservationsById.clear();
        for (Reservation reservation : previousReservations) {
            reservationsById.put(reservation.getReservationId(), reservation.copy());
        }

        if (!persistenceEnabled) {
            return;
        }

        try {
            zoneFileService.saveZone(previousZoneSnapshot);
            reservationService.saveAll(previousReservations);
        } catch (RuntimeException ignored) {
            concurrentLog.append("Advertencia: no se pudo revertir completamente el estado persistido despues de un error.");
        }
    }

    private void restoreZoneState(Zone zone, Zone previousZoneSnapshot) {
        Seat[][] currentMatrix = zone.getSeatMatrix();
        Seat[][] previousMatrix = previousZoneSnapshot.getSeatMatrix();

        for (int row = 0; row < currentMatrix.length; row++) {
            for (int column = 0; column < currentMatrix[row].length; column++) {
                currentMatrix[row][column].restoreState(previousMatrix[row][column].snapshotState());
            }
        }

        zone.rebuildAvailabilitySemaphore();
    }

    private void scheduleExpiration(Reservation reservation) {
        cancelScheduledExpiration(reservation.getReservationId());

        // Cada reserva activa programa su propia liberacion automatica.
        long delay = Math.max(0L, reservation.remainingMillis(clock));
        ScheduledFuture<?> task = ttlScheduler.schedule(
                () -> releaseReservation(reservation.getReservationId(), reservation.getUsername(), ReservationStatus.EXPIRED, true),
                delay,
                TimeUnit.MILLISECONDS
        );
        expirationTasks.put(reservation.getReservationId(), task);
    }

    private void cancelScheduledExpiration(String reservationId) {
        ScheduledFuture<?> task = expirationTasks.remove(reservationId);
        if (task != null) {
            task.cancel(false);
        }
    }

    private String buildReleaseLogMessage(Reservation reservation, ReservationStatus status) {
        if (status == ReservationStatus.CANCELLED) {
            return "Reserva cancelada: usuario=" + reservation.getUsername()
                    + ", zona=" + reservation.getZoneName()
                    + ", asientos=" + reservation.getSeats()
                    + ", reserva=" + reservation.getReservationId() + ".";
        }

        return "Reserva expirada: usuario=" + reservation.getUsername()
                + ", zona=" + reservation.getZoneName()
                + ", asientos=" + reservation.getSeats()
                + ", reserva=" + reservation.getReservationId() + ".";
    }

    private String nextReservationId() {
        return "RES-" + Instant.now(clock).toEpochMilli() + "-" + reservationSequence.incrementAndGet();
    }

    private String now() {
        return Instant.now(clock).toString();
    }

    private Zone resolveZone(String zoneName) {
        return zonesByKey.get(normalizeZoneKey(zoneName));
    }

    private String normalizeZoneKey(String zoneName) {
        return zoneName == null ? "" : zoneName.trim().toUpperCase(Locale.ROOT);
    }

    private String resolveMessage(RuntimeException ex, String fallback) {
        return ex.getMessage() == null || ex.getMessage().isBlank() ? fallback : ex.getMessage();
    }

    private String buildUnavailableSeatsMessage(List<String> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) {
            return "Algunos asientos ya no estan disponibles.";
        }

        if (seatIds.size() == 1) {
            return "El asiento " + seatIds.get(0) + " ya no esta disponible.";
        }

        return "Los asientos " + String.join(", ", seatIds) + " ya no estan disponibles.";
    }

    private String resolveInactiveReservationMessage(ReservationStatus status) {
        switch (status) {
            case PURCHASED:
                return "La reserva ya fue confirmada como compra.";
            case CANCELLED:
                return "La reserva ya fue cancelada.";
            case EXPIRED:
                return "La reserva ya expiro.";
            case ACTIVE:
                return "La reserva se mantiene activa.";
            default:
                return "La reserva ya no se encuentra activa.";
        }
    }

    private ThreadFactory createTtlThreadFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "reservation-ttl-cleaner");
            thread.setDaemon(true);
            return thread;
        };
    }
}
