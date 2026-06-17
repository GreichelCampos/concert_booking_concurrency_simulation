package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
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

   private static final long DEFAULT_TTL_MILLIS = TimeUnit.SECONDS.toMillis(90);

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

    private static final class StartupSeatAssignment {

        private final String username;
        private final String reservationId;

        private StartupSeatAssignment(String username, String reservationId) {
            this.username = username;
            this.reservationId = reservationId;
        }
    }

    private final Map<String, Zone> zonesByKey = new HashMap<>();
    private final Map<String, Reservation> reservationsById = new HashMap<>();
    private final Map<String, ScheduledFuture<?>> expirationTasks = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock zoneCatalogLock = new ReentrantReadWriteLock(true);
    private final ReentrantReadWriteLock reservationTableLock = new ReentrantReadWriteLock(true);
    private final ScheduledExecutorService ttlScheduler;
    private final AtomicLong reservationSequence = new AtomicLong();
    private final ZoneFileService zoneFileService;
    private final ReservationService reservationService;
    private final ConcurrentLog concurrentLog;
    private final Clock clock;
    private final long defaultTtlMillis;
    private final boolean persistenceEnabled;
    private boolean reservationStorageCleanupNeeded;
    private volatile String zoneFilesSignature;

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
        this.zoneFilesSignature = resolveZoneFilesSignature();

        loadZones(zones);
        loadReservations(reservations);
        clearTransientStateOnStartup();
    }

    public ReservationResult reserveSeats(String username, String zoneName, List<String> seatIds) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
            return reserveSeats(username, zoneName, seatIds, defaultTtlMillis);
        } finally {
            catalogReadLock.unlock();
        }
    }

    public ReservationResult reserveSeats(String username, String zoneName, List<String> seatIds, long ttlMillis) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
                    for (Seat seat : lockedSeats) {
                        if (unavailableSeatIds.contains(seat.getSeatId())) {
                            appendSeatLog(username, "RESERVE_SEATS", zone.getName(), seat, seat.getStatus(),
                                    seat.getStatus(), "REJECTED",
                                    "El asiento " + seat.getSeatId() + " ya no estaba disponible para la reserva.");
                        }
                    }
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
                    acquireAvailabilityPermits(zone, seatsToReserve.size());
                    String timestamp = now();
                    for (Seat seat : lockedSeats) {
                        if (!seatsToReserve.contains(seat.getSeatId())) {
                            continue;
                        }

                        SeatStatus previousStatus = seat.getStatus();
                        if (!seat.reserve(username, workingReservation.getReservationId(), timestamp)) {
                            throw new IllegalStateException("No fue posible bloquear temporalmente el asiento " + seat.getSeatId() + ".");
                        }
                        workingReservation.addSeat(zone.getName(), seat.getSeatId());
                        appendSeatLog(username, "RESERVE_SEATS", zone.getName(), seat, previousStatus,
                                SeatStatus.RESERVED, "SUCCESS",
                                "Asiento bloqueado temporalmente dentro de una reserva multiple.");
                    }

                    workingReservation.restartTtl(ttlMillis, clock);
                    reservationsById.put(workingReservation.getReservationId(), workingReservation);
                    persistCurrentState(List.of(zone));
                    scheduleExpiration(workingReservation);

                    appendReservationSummaryLog(username, "RESERVATION_UPDATED", workingReservation, "SUCCESS",
                            "Reserva temporal actualizada.");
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public ReservationResult toggleSeat(String username, String zoneName, String seatId) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
            return toggleSeat(username, zoneName, seatId, defaultTtlMillis);
        } finally {
            catalogReadLock.unlock();
        }
    }

    public ReservationResult toggleSeat(String username, String zoneName, String seatId, long ttlMillis) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
                        SeatStatus previousStatus = seat.getStatus();
                        if (!seat.releaseReservation(activeReservationId, timestamp)) {
                            throw new IllegalStateException("No fue posible liberar el asiento " + normalizedSeatId + ".");
                        }
                        releaseAvailabilityPermits(zone, 1);

                        activeReservation.removeSeat(zone.getName(), normalizedSeatId);
                        if (activeReservation.hasAnySeatSelected()) {
                            activeReservation.restartTtl(ttlMillis, clock);
                            persistCurrentState(List.of(zone));
                            scheduleExpiration(activeReservation);

                            appendSeatLog(username, "SEAT_TOGGLE_RELEASE", zone.getName(), seat, previousStatus,
                                    SeatStatus.AVAILABLE, "SUCCESS", "Asiento liberado de reserva temporal.");
                            return ReservationResult.success("Asiento liberado correctamente.", activeReservation);
                        }

                        activeReservation.setStatus(ReservationStatus.CANCELLED);
                        activeReservation.setExpiresAt(timestamp);
                        reservationsById.remove(activeReservationId);
                        persistCurrentState(List.of(zone));
                        cancelScheduledExpiration(activeReservationId);

                        appendSeatLog(username, "SEAT_TOGGLE_RELEASE", zone.getName(), seat, previousStatus,
                                SeatStatus.AVAILABLE, "CANCELLED",
                                "Asiento liberado. Ya no quedan asientos en la reserva temporal.");
                        appendReservationSummaryLog(username, "RESERVATION_EMPTIED", activeReservation, "CANCELLED",
                                "Reserva temporal vaciada por el cliente.");
                        return ReservationResult.success("Asiento liberado. Ya no quedan asientos en la reserva temporal.", activeReservation);
                    } catch (RuntimeException ex) {
                        rollbackTransaction(previousZoneSnapshots, previousReservationSnapshot);
                        return ReservationResult.failure(resolveMessage(ex, "No fue posible actualizar la reserva temporal."));
                    }
                }

                if (seat.getStatus() == SeatStatus.SOLD) {
                    appendSeatLog(username, "SEAT_TOGGLE_SELECT", zone.getName(), seat, SeatStatus.SOLD,
                            SeatStatus.SOLD, "REJECTED", "El asiento " + normalizedSeatId + " ya fue vendido.");
                    return ReservationResult.failure("El asiento " + normalizedSeatId + " ya fue vendido.");
                }

                if (seat.getStatus() == SeatStatus.RESERVED) {
                    appendSeatLog(username, "SEAT_TOGGLE_SELECT", zone.getName(), seat, SeatStatus.RESERVED,
                            SeatStatus.RESERVED, "REJECTED",
                            "El asiento " + normalizedSeatId + " esta bloqueado temporalmente por otro cliente.");
                    return ReservationResult.failure("El asiento " + normalizedSeatId + " esta bloqueado temporalmente por otro cliente.");
                }

                Map<String, Zone> previousZoneSnapshots = captureZoneSnapshots(List.of(zone));
                List<Reservation> previousReservationSnapshot = snapshotReservationsUnsafe();

                try {
                    Reservation workingReservation = activeReservation == null
                            ? Reservation.temporary(nextReservationId(), username, new LinkedHashMap<>(), ttlMillis, clock)
                            : activeReservation;
                    acquireAvailabilityPermits(zone, 1);
                    String timestamp = now();
                    SeatStatus previousStatus = seat.getStatus();

                    if (!seat.reserve(username, workingReservation.getReservationId(), timestamp)) {
                        appendSeatLog(username, "SEAT_TOGGLE_SELECT", zone.getName(), seat, previousStatus,
                                seat.getStatus(), "REJECTED",
                                "El asiento " + normalizedSeatId + " ya no estaba disponible al intentar bloquearlo.");
                        throw new IllegalStateException("El asiento " + normalizedSeatId + " ya no esta disponible.");
                    }

                    workingReservation.addSeat(zone.getName(), normalizedSeatId);
                    workingReservation.restartTtl(ttlMillis, clock);
                    reservationsById.put(workingReservation.getReservationId(), workingReservation);
                    persistCurrentState(List.of(zone));
                    scheduleExpiration(workingReservation);

                    appendSeatLog(username, "SEAT_TOGGLE_SELECT", zone.getName(), seat, previousStatus,
                            SeatStatus.RESERVED, "SUCCESS", "Asiento bloqueado temporalmente.");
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public ReservationResult confirmPurchase(String reservationId, String username) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
                            SeatStatus previousStatus = seat.getStatus();
                            if (!seat.confirmSale(current.getReservationId(), timestamp)) {
                                throw new IllegalStateException("No fue posible vender el asiento " + seat.getSeatId() + ".");
                            }
                            appendSeatLog(current.getUsername(), "CONFIRM_PURCHASE", context.zone.getName(), seat,
                                    previousStatus, SeatStatus.SOLD, "PURCHASED", "Asiento vendido.");
                        }
                    }

                    current.setStatus(ReservationStatus.PURCHASED);
                    reservationsById.remove(current.getReservationId());
                    persistCurrentState(extractZones(contexts));
                    cancelScheduledExpiration(current.getReservationId());

                    appendReservationSummaryLog(current.getUsername(), "PURCHASE_CONFIRMED", current, "PURCHASED",
                            "Compra confirmada.");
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public ReservationResult cancelReservation(String reservationId, String username) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
            return releaseReservation(reservationId, username, ReservationStatus.CANCELLED, false);
        } finally {
            catalogReadLock.unlock();
        }
    }

    public ReservationResult releaseActiveReservationOnExit(String username) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
        if (username == null || username.isBlank()) {
            return ReservationResult.failure("Debe indicar el usuario del cliente que se cierra.");
        }

        Reservation activeReservation = findActiveReservationByUsername(username).orElse(null);
        if (activeReservation == null) {
            return ReservationResult.success("El cliente no tenia una reserva activa al cerrar.", null);
        }

        ReservationResult result = releaseReservation(
                activeReservation.getReservationId(),
                username,
                ReservationStatus.CANCELLED,
                false
        );

        if (result.successful() && result.reservation() != null) {
            Reservation releasedReservation = result.reservation();
            ReservationStatus finalStatus = releasedReservation.getStatus();
            appendReservationSummaryLog(
                    username,
                    "CLIENT_EXIT_RELEASE",
                    releasedReservation,
                    mapReservationStatusToResult(finalStatus),
                    buildClientExitReleaseMessage(releasedReservation, finalStatus)
            );
        }

        return result.successful()
                ? ReservationResult.success("Reserva temporal liberada por cierre del cliente.", result.reservation())
                : result;
        } finally {
            catalogReadLock.unlock();
        }
    }

    public void releaseExpiredReservations() {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
        List<Reservation> activeReservations = getActiveReservationsSnapshot();
        for (Reservation reservation : activeReservations) {
            if (reservation.hasExpired(clock)) {
                releaseReservation(reservation.getReservationId(), reservation.getUsername(), ReservationStatus.EXPIRED, true);
            }
        }
        } finally {
            catalogReadLock.unlock();
        }
    }

    public Optional<Reservation> findActiveReservationByUsername(String username) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public Optional<Reservation> findReservationById(String reservationId) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public Optional<Zone> getZoneSnapshot(String zoneName) {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public List<Zone> getZoneSnapshots() {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public List<ZoneSummary> getZoneSummaries() {
        ReentrantReadWriteLock.ReadLock catalogReadLock = zoneCatalogLock.readLock();
        catalogReadLock.lock();
        try {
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
        } finally {
            catalogReadLock.unlock();
        }
    }

    public void refreshZonesFromDiskIfChanged() {
        if (!persistenceEnabled || zoneFileService == null) {
            return;
        }

        String currentSignature = resolveZoneFilesSignature();
        if (currentSignature.equals(zoneFilesSignature)) {
            return;
        }

        ReentrantReadWriteLock.WriteLock catalogWriteLock = zoneCatalogLock.writeLock();
        catalogWriteLock.lock();
        try {
            String refreshedSignature = resolveZoneFilesSignature();
            if (refreshedSignature.equals(zoneFilesSignature)) {
                return;
            }

            List<Zone> reloadedZones = zoneFileService.getZones();
            zonesByKey.clear();
            loadZones(reloadedZones);
            cancelAllExpirationTasks();

            boolean hadActiveReservations = !reservationsById.isEmpty();
            reservationsById.clear();
            if (hadActiveReservations) {
                persistReservationsOnly();
            }

            zoneFilesSignature = refreshedSignature;
            concurrentLog.append(concurrentLog.createEntry(
                    "SYSTEM",
                    "ZONE_FILES_RELOADED",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "INFO",
                    hadActiveReservations
                            ? "Se recargaron las zonas desde JSON y se limpiaron reservas temporales activas para mantener consistencia."
                            : "Se recargaron las zonas desde JSON despues de detectar cambios en disco."
            ));
        } finally {
            catalogWriteLock.unlock();
        }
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
                    SeatStatus previousStatus = seat.getStatus();
                    seat.releaseReservation(reservation.getReservationId(), timestamp);
                    appendSeatLog(reservation.getUsername(), "RESERVATION_RELEASE", context.zone.getName(), seat,
                            previousStatus, SeatStatus.AVAILABLE, mapReservationStatusToResult(newStatus),
                            buildSeatReleaseMessage(newStatus, reservation.getReservationId()));
                }
                releaseAvailabilityPermits(context.zone, reservation.getSeatsForZone(context.zone.getName()).size());
            }

            reservation.setStatus(newStatus);
            reservation.setExpiresAt(timestamp);
            reservationsById.remove(reservation.getReservationId());
            persistCurrentState(extractZones(contexts));
            cancelScheduledExpiration(reservation.getReservationId());

            appendReservationSummaryLog(reservation.getUsername(), "RESERVATION_RELEASE", reservation,
                    mapReservationStatusToResult(newStatus), buildReleaseLogMessage(reservation, newStatus));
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
                if (runtimeReservation.isActive()) {
                    reservationsById.put(runtimeReservation.getReservationId(), runtimeReservation);
                } else {
                    reservationStorageCleanupNeeded = true;
                }
            }
        } finally {
            writeLock.unlock();
        }
    }

    private void clearTransientStateOnStartup() {
        boolean stateUpdated = reservationStorageCleanupNeeded;
        List<Zone> updatedZones = new ArrayList<>();
        String timestamp = now();
        List<Reservation> startupReservations = new ArrayList<>(snapshotReservationsUnsafe());
        startupReservations.sort(Comparator.comparing(Reservation::getCreatedInstant).reversed());

        Map<String, Reservation> recoveredReservations = new LinkedHashMap<>();
        Map<String, StartupSeatAssignment> expectedSeats = new HashMap<>();
        int expiredReservations = 0;
        int invalidReservations = 0;

        for (Reservation reservation : startupReservations) {
            if (reservation == null) {
                continue;
            }

            if (!reservation.isActive() || reservation.hasExpired(clock)) {
                expiredReservations++;
                stateUpdated = true;
                continue;
            }

            String username = reservation.getUsername();
            if (username == null || username.isBlank() || recoveredReservations.containsKey(username)) {
                invalidReservations++;
                stateUpdated = true;
                continue;
            }

            if (!canRecoverReservation(reservation, expectedSeats)) {
                invalidReservations++;
                stateUpdated = true;
                continue;
            }

            recoveredReservations.put(username, reservation.copy());
        }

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
                        if (seat == null) {
                            continue;
                        }

                        StartupSeatAssignment assignment = expectedSeats.get(buildSeatKey(zone.getName(), seat.getSeatId()));
                        if (assignment == null) {
                            if (seat.getStatus() == SeatStatus.RESERVED && seat.releaseReservation(null, timestamp)) {
                                zoneUpdated = true;
                                stateUpdated = true;
                            }
                            continue;
                        }

                        if (seat.getStatus() == SeatStatus.SOLD) {
                            continue;
                        }

                        if (seat.getStatus() != SeatStatus.RESERVED
                                || !assignment.reservationId.equals(seat.getReservationId())
                                || !assignment.username.equals(seat.getReservedBy())) {
                            seat.restoreState(new Seat.SeatState(
                                    SeatStatus.RESERVED,
                                    assignment.username,
                                    assignment.reservationId,
                                    timestamp
                            ));
                            zoneUpdated = true;
                            stateUpdated = true;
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
            reservationsById.clear();
            for (Reservation recoveredReservation : recoveredReservations.values()) {
                reservationsById.put(recoveredReservation.getReservationId(), recoveredReservation);
            }
        } finally {
            writeLock.unlock();
        }

        if (stateUpdated || !updatedZones.isEmpty()) {
            persistCurrentState(updatedZones);
            concurrentLog.append(concurrentLog.createEntry(
                    "SYSTEM",
                    "STARTUP_CLEANUP",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "INFO",
                    "Recuperacion de arranque completada: reservas activas recuperadas="
                    + recoveredReservations.size()
                    + ", reservas expiradas liberadas=" + expiredReservations
                    + ", reservas inconsistentes descartadas=" + invalidReservations + "."
            ));
        }

        for (Reservation recoveredReservation : recoveredReservations.values()) {
            scheduleExpiration(recoveredReservation);
        }

        reservationStorageCleanupNeeded = false;
    }

    private boolean canRecoverReservation(Reservation reservation, Map<String, StartupSeatAssignment> expectedSeats) {
        Map<String, List<String>> seatsByZone = reservation.getSeatsByZone();
        if (seatsByZone == null || seatsByZone.isEmpty()) {
            return false;
        }

        Map<String, StartupSeatAssignment> reservationSeatAssignments = new HashMap<>();

        for (Map.Entry<String, List<String>> entry : seatsByZone.entrySet()) {
            Zone zone = resolveZone(entry.getKey());
            if (zone == null) {
                return false;
            }

            List<String> normalizedSeatIds;
            try {
                normalizedSeatIds = zone.normalizeSeatIds(entry.getValue());
            } catch (IllegalArgumentException ex) {
                return false;
            }

            for (String seatId : normalizedSeatIds) {
                Seat seat;
                try {
                    seat = zone.findSeatById(seatId);
                } catch (IllegalArgumentException ex) {
                    return false;
                }

                if (seat.getStatus() == SeatStatus.SOLD) {
                    return false;
                }

                String seatKey = buildSeatKey(zone.getName(), seatId);
                if (expectedSeats.containsKey(seatKey) || reservationSeatAssignments.containsKey(seatKey)) {
                    return false;
                }

                reservationSeatAssignments.put(
                        seatKey,
                        new StartupSeatAssignment(reservation.getUsername(), reservation.getReservationId())
                );
            }
        }

        expectedSeats.putAll(reservationSeatAssignments);
        return true;
    }

    private String buildSeatKey(String zoneName, String seatId) {
        return normalizeZoneKey(zoneName) + "|" + (seatId == null ? "" : seatId.trim().toUpperCase(Locale.ROOT));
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
            alignSemaphoreWithZoneState(zone);
            uniqueZones.put(normalizeZoneKey(zone.getName()), zone);
        }

        if (!persistenceEnabled) {
            return;
        }

        for (Zone zone : uniqueZones.values()) {
            zoneFileService.saveZone(zone);
        }
        reservationService.saveAll(snapshotReservationsUnsafe());
        zoneFilesSignature = resolveZoneFilesSignature();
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
            zoneFilesSignature = resolveZoneFilesSignature();
        } catch (RuntimeException ignored) {
            concurrentLog.append(concurrentLog.createEntry(
                    "SYSTEM",
                    "ROLLBACK_WARNING",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "INFO",
                    "Advertencia: no se pudo revertir completamente el estado persistido despues de un error."
            ));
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

    private void acquireAvailabilityPermits(Zone zone, int seats) {
        if (zone == null || seats <= 0) {
            return;
        }

        try {
            if (zone.tryAcquireAvailableSeats(seats, 0L, TimeUnit.MILLISECONDS)) {
                return;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La reserva fue interrumpida al esperar los permisos de la zona.", ex);
        }

        zone.rebuildAvailabilitySemaphore();
        try {
            if (zone.tryAcquireAvailableSeats(seats, 0L, TimeUnit.MILLISECONDS)) {
                concurrentLog.append(concurrentLog.createEntry(
                        "SYSTEM",
                        "SEMAPHORE_RESYNC",
                        zone.getName(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        "INFO",
                        "Se reconstruyo el semaforo de la zona antes de continuar con la operacion."
                ));
                return;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La reserva fue interrumpida al esperar los permisos de la zona.", ex);
        }

        throw new IllegalStateException("La zona " + zone.getName()
                + " no tiene suficientes permisos disponibles en su semaforo.");
    }

    private void releaseAvailabilityPermits(Zone zone, int seats) {
        if (zone == null || seats <= 0) {
            return;
        }

        zone.releaseAvailableSeats(seats);
        alignSemaphoreWithZoneState(zone);
    }

    private void alignSemaphoreWithZoneState(Zone zone) {
        if (zone == null || zone.isAvailabilitySemaphoreConsistent()) {
            return;
        }

        int permitsBeforeResync = zone.getSemaphoreAvailablePermits();
        int availableSeats = zone.getAvailableSeats();
        zone.rebuildAvailabilitySemaphore();
        concurrentLog.append(concurrentLog.createEntry(
                "SYSTEM",
                "SEMAPHORE_RESYNC",
                zone.getName(),
                null,
                null,
                null,
                String.valueOf(permitsBeforeResync),
                String.valueOf(availableSeats),
                "INFO",
                "Se resincronizo el semaforo de la zona con la matriz de asientos."
        ));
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

    private void cancelAllExpirationTasks() {
        expirationTasks.values().forEach(task -> task.cancel(false));
        expirationTasks.clear();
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

    private String buildClientExitReleaseMessage(Reservation reservation, ReservationStatus status) {
        if (status == ReservationStatus.EXPIRED) {
            return "El cliente se cerro, pero la reserva ya habia expirado antes de liberarse.";
        }

        return "Reserva temporal liberada por cierre normal del cliente.";
    }

    private String buildSeatReleaseMessage(ReservationStatus status, String reservationId) {
        return switch (status) {
            case CANCELLED -> "Asiento liberado por cancelacion de la reserva " + reservationId + ".";
            case EXPIRED -> "Asiento liberado por expiracion de la reserva " + reservationId + ".";
            case PURCHASED, ACTIVE -> "Asiento liberado desde la reserva " + reservationId + ".";
        };
    }

    private String mapReservationStatusToResult(ReservationStatus status) {
        return switch (status) {
            case CANCELLED -> "CANCELLED";
            case EXPIRED -> "EXPIRED";
            case PURCHASED -> "PURCHASED";
            case ACTIVE -> "SUCCESS";
        };
    }

    private void appendSeatLog(String client, String operation, String zoneName, Seat seat,
            SeatStatus previousStatus, SeatStatus newStatus, String result, String message) {
        concurrentLog.append(buildSeatLogEntry(client, operation, zoneName, seat, previousStatus, newStatus, result, message));
    }

    private LogEntry buildSeatLogEntry(String client, String operation, String zoneName, Seat seat,
            SeatStatus previousStatus, SeatStatus newStatus, String result, String message) {
        return concurrentLog.createEntry(
                client,
                operation,
                zoneName,
                seat == null ? null : seat.getSeatId(),
                seat == null ? null : seat.getRow() + 1,
                seat == null ? null : seat.getColumn() + 1,
                previousStatus == null ? null : previousStatus.name(),
                newStatus == null ? null : newStatus.name(),
                result,
                message
        );
    }

    private void appendReservationSummaryLog(String client, String operation, Reservation reservation,
            String result, String message) {
        concurrentLog.append(concurrentLog.createEntry(
                client,
                operation,
                reservation == null ? null : reservation.getZoneName(),
                null,
                null,
                null,
                null,
                null,
                result,
                message + " reserva=" + (reservation == null ? "-" : reservation.getReservationId())
                + ", zonas=" + (reservation == null ? "-" : reservation.getSeatsByZone())
        ));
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

    private String resolveZoneFilesSignature() {
        if (!persistenceEnabled || zoneFileService == null) {
            return "";
        }
        return zoneFileService.buildZoneFilesSignature();
    }
}
