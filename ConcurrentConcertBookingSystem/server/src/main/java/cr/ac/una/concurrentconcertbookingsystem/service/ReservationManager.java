package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.ReservationStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.model.ZoneSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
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

    private static final class Holder {

        private static final ReservationManager INSTANCE = new ReservationManager(
                new ZoneFileService(),
                new ReservationService(),
                ConcurrentLog.getInstance(),
                Clock.systemDefaultZone(),
                DEFAULT_TTL_MILLIS
        );
    }

    private static final class ZoneOperationContext {

        private final Zone zone;
        private final List<String> seatIds;
        private List<Seat> lockedSeats;

        private ZoneOperationContext(Zone zone, List<String> seatIds) {
            this.zone = zone;
            this.seatIds = seatIds == null ? List.of() : new ArrayList<>(seatIds);
            this.lockedSeats = List.of();
        }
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
        clearTransientStateOnStartup();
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

        zone.lockZone();
        List<Seat> lockedSeats = List.of();

        try {
            lockedSeats = zone.lockSeatsInOrder(normalizedSeatIds);
            ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
            writeLock.lock();

            try {
                Reservation activeReservation = findActiveReservationByUsernameUnsafe(username).orElse(null);
                String activeReservationId = activeReservation == null ? null : activeReservation.getReservationId();
                List<String> seatsToReserve = new ArrayList<>();
                List<String> unavailableSeatIds = new ArrayList<>();

                for (Seat seat : lockedSeats) {
                    if (activeReservationId != null && seat.isReservedBy(activeReservationId)) {
                        continue;
                    }

                    if (seat.getStatus() == SeatStatus.AVAILABLE) {
                        seatsToReserve.add(seat.getSeatId());
                    } else {
                        unavailableSeatIds.add(seat.getSeatId());
                    }
                }

                if (!unavailableSeatIds.isEmpty()) {
                    return ReservationResult.failure(buildUnavailableSeatsMessage(unavailableSeatIds));
                }

                Reservation workingReservation = activeReservation == null
                        ? Reservation.temporary(nextReservationId(), username, new LinkedHashMap<>(), ttlMillis, clock)
                        : activeReservation;

                if (seatsToReserve.isEmpty()) {
                    workingReservation.restartTtl(ttlMillis, clock);
                    persistReservationsOnly();
                    scheduleExpiration(workingReservation);
                    return ReservationResult.success("La reserva temporal se mantuvo activa.", workingReservation);
                }

                Map<String, Zone> previousZoneSnapshots = captureZoneSnapshots(List.of(zone));
                List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

                try {
                    String timestamp = now();
                    for (Seat seat : lockedSeats) {
                        if (!seatsToReserve.contains(seat.getSeatId())) {
                            continue;
                        }

                        if (!seat.reserve(username, workingReservation.getReservationId(), timestamp)) {
                            throw new IllegalStateException("No fue posible bloquear temporalmente el asiento " + seat.getSeatId() + ".");
                        }
                        workingReservation.addSeat(zone.getName(), seat.getSeatId());
                    }

                    workingReservation.restartTtl(ttlMillis, clock);
                    reservationsById.put(workingReservation.getReservationId(), workingReservation);
                    persistCurrentState(List.of(zone));
                    scheduleExpiration(workingReservation);

                    concurrentLog.append("Reserva temporal actualizada: usuario=" + username
                            + ", zonas=" + workingReservation.getSeatsByZone()
                            + ", reserva=" + workingReservation.getReservationId() + ".");
                    return ReservationResult.success("Asientos bloqueados temporalmente.", workingReservation);
                } catch (RuntimeException ex) {
                    rollbackTransaction(previousZoneSnapshots, previousReservationSnapshot);
                    return ReservationResult.failure(resolveMessage(ex, "No fue posible completar la reserva."));
                }
            } finally {
                writeLock.unlock();
            }
        } finally {
            zone.unlockSeats(lockedSeats);
            zone.unlockZone();
        }
    }

    public ReservationResult toggleSeat(String username, String zoneName, String seatId) {
        return toggleSeat(username, zoneName, seatId, defaultTtlMillis);
    }

    public ReservationResult toggleSeat(String username, String zoneName, String seatId, long ttlMillis) {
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
            normalizedSeatIds = zone.normalizeSeatIds(List.of(seatId));
        } catch (IllegalArgumentException ex) {
            return ReservationResult.failure(ex.getMessage());
        }

        String normalizedSeatId = normalizedSeatIds.get(0);
        zone.lockZone();
        List<Seat> lockedSeats = List.of();

        try {
            lockedSeats = zone.lockSeatsInOrder(List.of(normalizedSeatId));
            Seat seat = lockedSeats.get(0);
            ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
            writeLock.lock();

            try {
                Reservation activeReservation = findActiveReservationByUsernameUnsafe(username).orElse(null);
                String activeReservationId = activeReservation == null ? null : activeReservation.getReservationId();

                if (activeReservation != null && seat.isReservedBy(activeReservationId)) {
                    Map<String, Zone> previousZoneSnapshots = captureZoneSnapshots(List.of(zone));
                    List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

                    try {
                        String timestamp = now();
                        if (!seat.releaseReservation(activeReservationId, timestamp)) {
                            throw new IllegalStateException("No fue posible liberar el asiento " + normalizedSeatId + ".");
                        }

                        activeReservation.removeSeat(zone.getName(), normalizedSeatId);
                        if (activeReservation.hasAnySeatSelected()) {
                            activeReservation.restartTtl(ttlMillis, clock);
                            persistCurrentState(List.of(zone));
                            scheduleExpiration(activeReservation);

                            concurrentLog.append("Asiento liberado de reserva temporal: usuario=" + username
                                    + ", zona=" + zone.getName()
                                    + ", asiento=" + normalizedSeatId
                                    + ", reserva=" + activeReservationId + ".");
                            return ReservationResult.success("Asiento liberado correctamente.", activeReservation);
                        }

                        activeReservation.setStatus(ReservationStatus.CANCELLED);
                        activeReservation.setExpiresAt(timestamp);
                        persistCurrentState(List.of(zone));
                        cancelScheduledExpiration(activeReservationId);

                        concurrentLog.append("Reserva temporal vaciada por el cliente: usuario=" + username
                                + ", reserva=" + activeReservationId + ".");
                        return ReservationResult.success("Asiento liberado. Ya no quedan asientos en la reserva temporal.", activeReservation);
                    } catch (RuntimeException ex) {
                        rollbackTransaction(previousZoneSnapshots, previousReservationSnapshot);
                        return ReservationResult.failure(resolveMessage(ex, "No fue posible actualizar la reserva temporal."));
                    }
                }

                if (seat.getStatus() == SeatStatus.SOLD) {
                    return ReservationResult.failure("El asiento " + normalizedSeatId + " ya fue vendido.");
                }

                if (seat.getStatus() == SeatStatus.RESERVED) {
                    return ReservationResult.failure("El asiento " + normalizedSeatId + " esta bloqueado temporalmente por otro cliente.");
                }

                Map<String, Zone> previousZoneSnapshots = captureZoneSnapshots(List.of(zone));
                List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

                try {
                    Reservation workingReservation = activeReservation == null
                            ? Reservation.temporary(nextReservationId(), username, new LinkedHashMap<>(), ttlMillis, clock)
                            : activeReservation;
                    String timestamp = now();

                    if (!seat.reserve(username, workingReservation.getReservationId(), timestamp)) {
                        throw new IllegalStateException("El asiento " + normalizedSeatId + " ya no esta disponible.");
                    }

                    workingReservation.addSeat(zone.getName(), normalizedSeatId);
                    workingReservation.restartTtl(ttlMillis, clock);
                    reservationsById.put(workingReservation.getReservationId(), workingReservation);
                    persistCurrentState(List.of(zone));
                    scheduleExpiration(workingReservation);

                    concurrentLog.append("Asiento bloqueado temporalmente: usuario=" + username
                            + ", zona=" + zone.getName()
                            + ", asiento=" + normalizedSeatId
                            + ", reserva=" + workingReservation.getReservationId() + ".");
                    return ReservationResult.success("Asiento bloqueado temporalmente.", workingReservation);
                } catch (RuntimeException ex) {
                    rollbackTransaction(previousZoneSnapshots, previousReservationSnapshot);
                    return ReservationResult.failure(resolveMessage(ex, "No fue posible actualizar la reserva temporal."));
                }
            } finally {
                writeLock.unlock();
            }
        } finally {
            zone.unlockSeats(lockedSeats);
            zone.unlockZone();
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

        List<ZoneOperationContext> contexts;
        try {
            contexts = lockReservationContexts(snapshot.getSeatsByZone());
        } catch (IllegalArgumentException ex) {
            return ReservationResult.failure(ex.getMessage());
        }

        try {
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

                if (current.hasExpired(clock)) {
                    releaseReservationUnderCurrentLocks(
                            contexts,
                            current,
                            ReservationStatus.EXPIRED,
                            "La reserva expiro y los asientos fueron liberados."
                    );
                    return ReservationResult.failure("La reserva expiro antes de confirmar la compra.");
                }

                for (ZoneOperationContext context : contexts) {
                    for (Seat seat : context.lockedSeats) {
                        if (!seat.isReservedBy(current.getReservationId())) {
                            return ReservationResult.failure("El asiento " + context.zone.getName() + "-" + seat.getSeatId()
                                    + " ya no pertenece a la reserva activa.");
                        }
                    }
                }

                Map<String, Zone> previousZoneSnapshots = captureZoneSnapshotsFromContexts(contexts);
                List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

                try {
                    String timestamp = now();
                    for (ZoneOperationContext context : contexts) {
                        for (Seat seat : context.lockedSeats) {
                            if (!seat.confirmSale(current.getReservationId(), timestamp)) {
                                throw new IllegalStateException("No fue posible vender el asiento " + seat.getSeatId() + ".");
                            }
                        }
                    }

                    current.setStatus(ReservationStatus.PURCHASED);
                    persistCurrentState(extractZones(contexts));
                    cancelScheduledExpiration(current.getReservationId());

                    concurrentLog.append("Compra confirmada: usuario=" + current.getUsername()
                            + ", zonas=" + current.getSeatsByZone()
                            + ", reserva=" + current.getReservationId() + ".");
                    return ReservationResult.success("Compra realizada con exito.", current);
                } catch (RuntimeException ex) {
                    rollbackTransaction(previousZoneSnapshots, previousReservationSnapshot);
                    return ReservationResult.failure(resolveMessage(ex, "No fue posible confirmar la compra."));
                }
            } finally {
                writeLock.unlock();
            }
        } finally {
            unlockReservationContexts(contexts);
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

    public List<ZoneSummary> getZoneSummaries() {
        List<ZoneSummary> summaries = new ArrayList<>();
        for (Zone zone : zonesByKey.values()) {
            zone.lockZone();
            try {
                summaries.add(new ZoneSummary(
                        zone.getName(),
                        zone.getAvailableSeats(),
                        zone.getReservedSeats(),
                        zone.getSoldSeats()
                ));
            } finally {
                zone.unlockZone();
            }
        }
        summaries.sort(Comparator.comparing(ZoneSummary::getName));
        return summaries;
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

        List<ZoneOperationContext> contexts;
        try {
            contexts = lockReservationContexts(snapshot.getSeatsByZone());
        } catch (IllegalArgumentException ex) {
            return ReservationResult.failure(ex.getMessage());
        }

        try {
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

                return releaseReservationUnderCurrentLocks(contexts, current, finalStatus, successMessage);
            } finally {
                writeLock.unlock();
            }
        } finally {
            unlockReservationContexts(contexts);
        }
    }

    private ReservationResult releaseReservationUnderCurrentLocks(List<ZoneOperationContext> contexts,
            Reservation reservation, ReservationStatus newStatus, String successMessage) {
        Map<String, Zone> previousZoneSnapshots = captureZoneSnapshotsFromContexts(contexts);
        List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

        try {
            String timestamp = now();
            for (ZoneOperationContext context : contexts) {
                for (Seat seat : context.lockedSeats) {
                    seat.releaseReservation(reservation.getReservationId(), timestamp);
                }
            }

            reservation.setStatus(newStatus);
            reservation.setExpiresAt(timestamp);
            persistCurrentState(extractZones(contexts));
            cancelScheduledExpiration(reservation.getReservationId());

            concurrentLog.append(buildReleaseLogMessage(reservation, newStatus));
            return ReservationResult.success(successMessage, reservation);
        } catch (RuntimeException ex) {
            rollbackTransaction(previousZoneSnapshots, previousReservationSnapshot);
            return ReservationResult.failure(resolveMessage(ex, "No fue posible liberar la reserva."));
        }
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

    private void clearTransientStateOnStartup() {
        boolean reservationTableUpdated = false;
        List<Zone> updatedZones = new ArrayList<>();
        String timestamp = now();

        for (Zone zone : zonesByKey.values()) {
            boolean zoneUpdated = false;
            zone.lockZone();
            try {
                Seat[][] matrix = zone.getSeatMatrix();
                if (matrix == null) {
                    continue;
                }

                for (Seat[] row : matrix) {
                    if (row == null) {
                        continue;
                    }
                    for (Seat seat : row) {
                        if (seat == null || seat.getStatus() != SeatStatus.RESERVED) {
                            continue;
                        }

                        if (seat.releaseReservation(null, timestamp)) {
                            zoneUpdated = true;
                        }
                    }
                }
            } finally {
                zone.unlockZone();
            }

            if (zoneUpdated) {
                updatedZones.add(zone);
            }
        }

        ReentrantReadWriteLock.WriteLock writeLock = reservationTableLock.writeLock();
        writeLock.lock();
        try {
            for (Reservation reservation : reservationsById.values()) {
                if (!reservation.isActive()) {
                    continue;
                }

                reservation.setStatus(ReservationStatus.EXPIRED);
                reservation.setExpiresAt(timestamp);
                reservationTableUpdated = true;
            }
        } finally {
            writeLock.unlock();
        }

        if (!updatedZones.isEmpty() || reservationTableUpdated) {
            persistCurrentState(updatedZones);
            concurrentLog.append("Limpieza de arranque: se liberaron bloqueos temporales y reservas activas previas.");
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

    private List<ZoneOperationContext> lockReservationContexts(Map<String, List<String>> seatsByZone) {
        if (seatsByZone == null || seatsByZone.isEmpty()) {
            throw new IllegalArgumentException("La reserva no contiene asientos asociados.");
        }

        List<ZoneOperationContext> contexts = new ArrayList<>();
        seatsByZone.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER))
                .forEach(entry -> {
                    Zone zone = resolveZone(entry.getKey());
                    if (zone == null) {
                        throw new IllegalArgumentException("La zona " + entry.getKey() + " no existe.");
                    }
                    contexts.add(new ZoneOperationContext(zone, zone.normalizeSeatIds(entry.getValue())));
                });

        try {
            for (ZoneOperationContext context : contexts) {
                context.zone.lockZone();
            }

            for (ZoneOperationContext context : contexts) {
                context.lockedSeats = context.zone.lockSeatsInOrder(context.seatIds);
            }
            return contexts;
        } catch (RuntimeException ex) {
            unlockReservationContexts(contexts);
            throw ex;
        }
    }

    private void unlockReservationContexts(List<ZoneOperationContext> contexts) {
        if (contexts == null || contexts.isEmpty()) {
            return;
        }

        for (int index = contexts.size() - 1; index >= 0; index--) {
            ZoneOperationContext context = contexts.get(index);
            context.zone.unlockSeats(context.lockedSeats);
            context.zone.unlockZone();
        }
    }

    private List<Zone> extractZones(List<ZoneOperationContext> contexts) {
        List<Zone> zones = new ArrayList<>();
        for (ZoneOperationContext context : contexts) {
            zones.add(context.zone);
        }
        return zones;
    }

    private Map<String, Zone> captureZoneSnapshotsFromContexts(List<ZoneOperationContext> contexts) {
        return captureZoneSnapshots(extractZones(contexts));
    }

    private Map<String, Zone> captureZoneSnapshots(List<Zone> zones) {
        Map<String, Zone> snapshots = new HashMap<>();
        for (Zone zone : zones) {
            snapshots.put(normalizeZoneKey(zone.getName()), zone.copySnapshot());
        }
        return snapshots;
    }

    private void persistCurrentState(List<Zone> updatedZones) {
        Map<String, Zone> uniqueZones = new LinkedHashMap<>();
        for (Zone zone : updatedZones) {
            zone.rebuildAvailabilitySemaphore();
            uniqueZones.put(normalizeZoneKey(zone.getName()), zone);
        }

        if (!persistenceEnabled) {
            return;
        }

        for (Zone zone : uniqueZones.values()) {
            zoneFileService.saveZone(zone);
        }
        reservationService.saveAll(snapshotReservationsUnsafe());
    }

    private void persistReservationsOnly() {
        if (!persistenceEnabled) {
            return;
        }

        reservationService.saveAll(snapshotReservationsUnsafe());
    }

    private void rollbackTransaction(Map<String, Zone> previousZoneSnapshots, List<Reservation> previousReservations) {
        for (Map.Entry<String, Zone> entry : previousZoneSnapshots.entrySet()) {
            Zone currentZone = zonesByKey.get(entry.getKey());
            if (currentZone != null) {
                restoreZoneState(currentZone, entry.getValue());
            }
        }

        reservationsById.clear();
        for (Reservation reservation : previousReservations) {
            reservationsById.put(reservation.getReservationId(), reservation.copy());
        }

        if (!persistenceEnabled) {
            return;
        }

        try {
            for (Zone snapshot : previousZoneSnapshots.values()) {
                zoneFileService.saveZone(snapshot);
            }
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
                    + ", zonas=" + reservation.getSeatsByZone()
                    + ", reserva=" + reservation.getReservationId() + ".";
        }

        return "Reserva expirada: usuario=" + reservation.getUsername()
                + ", zonas=" + reservation.getSeatsByZone()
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
        return switch (status) {
            case PURCHASED -> "La reserva ya fue confirmada como compra.";
            case CANCELLED -> "La reserva ya fue cancelada.";
            case EXPIRED -> "La reserva ya expiro.";
            case ACTIVE -> "La reserva se mantiene activa.";
        };
    }

    private ThreadFactory createTtlThreadFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "reservation-ttl-cleaner");
            thread.setDaemon(true);
            return thread;
        };
    }
}
