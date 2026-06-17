package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.ReservationStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import cr.ac.una.concurrentconcertbookingsystem.network.TcpConnectionSettings;
import cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.service.UserManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Simulacion TCP enfocada en el flujo final del proyecto:
 * clic por asiento, reserva multi-zona, TTL reiniciable y compra/cancelacion.
 */
public final class TcpConcurrencySimulation {

    private static final String SERVER_HOST = TcpConnectionSettings.DEFAULT_SERVER_BIND_HOST;
    private static final String CLIENT_HOST = TcpConnectionSettings.DEFAULT_CLIENT_HOST;
    private static final int PORT = 5051;
    private static final long TEST_TTL_MILLIS = TimeUnit.SECONDS.toMillis(5);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private TcpConcurrencySimulation() {
    }

    public static void main(String[] args) throws Exception {
        ConcurrentLog log = ConcurrentLog.inMemory();
        ReservationManager manager = new ReservationManager(
                List.of(
                        Zone.create("VIP", 2, 4),
                        Zone.create("Preferencial", 2, 3),
                        Zone.create("General", 2, 4)
                ),
                List.of(),
                log,
                TEST_TTL_MILLIS
        );

        ConcertBookingServer server = new ConcertBookingServer(
                manager,
                UserManager.getInstance(),
                log,
                SERVER_HOST,
                PORT
        );

        server.start();
        if (!server.isEmbeddedServerStarted()) {
            throw new IllegalStateException("No fue posible iniciar el servidor de prueba en el puerto " + PORT + ".");
        }

        try {
            printHeader("Inicio de prueba TCP concurrente");
            scenarioSameSeatToggleContention();
            scenarioMultiZoneSelectionAndTtlReset();
            scenarioCancellationReleasesSeats();
            scenarioCancellationWhileAnotherClientModifies();
            scenarioPurchaseBeforeExpiration();
            scenarioZoneSaturationConsistency();
            scenarioReservationPersistsAcrossReconnect();
            scenarioExplicitReleaseOnExit();
            scenarioAbruptClientCloseResolvedByTtl();
            scenarioStructuredLogs();
            printRecentLogs(new ConcertBookingClient(CLIENT_HOST, PORT).getLogs());
            printHeader("Resultado final");
            System.out.println("tcp_concurrency=OK");
        } finally {
            server.stop();
        }

        scenarioStartupCleanup();
    }

    private static void scenarioSameSeatToggleContention() throws Exception {
        printHeader("Escenario 1: dos clientes hacen clic en el mismo asiento");

        List<ToggleAttempt> attempts = runConcurrentToggleAttempts(
                "VIP",
                "A1",
                List.of("same-seat-user-1", "same-seat-user-2", "same-seat-user-3")
        );

        long successCount = attempts.stream().filter(ToggleAttempt::successful).count();
        assertCondition(successCount == 1L,
                "Solo un cliente debe bloquear A1 con clic inmediato, pero hubo " + successCount + " exitos.");

        Zone vip = requireZone("VIP");
        assertCondition(vip.findSeatById("A1").getStatus() == SeatStatus.RESERVED,
                "El asiento VIP-A1 debio quedar bloqueado temporalmente.");

        attempts.forEach(TcpConcurrencySimulation::printToggleAttempt);
        System.out.println("Estado VIP-A1 tras escenario 1: " + vip.findSeatById("A1").getStatus());
    }

    private static void scenarioMultiZoneSelectionAndTtlReset() {
        printHeader("Escenario 2: reserva multi-zona con reinicio de TTL");

        ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
        String username = "multi-zone-user";

        ReservationResult firstToggle = client.toggleSeat(username, "VIP", "A2");
        assertCondition(firstToggle.successful() && firstToggle.reservation() != null,
                "El primer toggle en VIP debio crear la reserva temporal.");
        printToggleAttempt(new ToggleAttempt(username, "VIP", "A2", firstToggle));

        sleepSilently(3500L);

        ReservationResult secondToggle = client.toggleSeat(username, "General", "B1");
        assertCondition(secondToggle.successful() && secondToggle.reservation() != null,
                "El segundo toggle en otra zona debio mantener una sola reserva activa.");
        printToggleAttempt(new ToggleAttempt(username, "General", "B1", secondToggle));

        Reservation reservationAfterSecondToggle = requireActiveReservation(username);
        assertCondition(reservationAfterSecondToggle.hasSeat("VIP", "A2"),
                "La reserva debio mantener VIP-A2.");
        assertCondition(reservationAfterSecondToggle.hasSeat("General", "B1"),
                "La reserva debio agregar General-B1.");
        assertCondition(reservationAfterSecondToggle.getSeatsByZone().size() == 2,
                "La reserva temporal debio contener dos zonas distintas.");

        sleepSilently(3500L);
        assertCondition(client.getActiveReservation(username).isPresent(),
                "El TTL debio reiniciarse al agregar un asiento en otra zona.");

        ReservationResult thirdToggle = client.toggleSeat(username, "General", "B1");
        assertCondition(thirdToggle.successful(),
                "Quitar un asiento tambien debio ser una operacion valida.");
        printToggleAttempt(new ToggleAttempt(username, "General", "B1", thirdToggle));

        sleepSilently(3500L);
        Reservation reservationAfterRemoval = requireActiveReservation(username);
        assertCondition(reservationAfterRemoval.hasSeat("VIP", "A2"),
                "La reserva debio conservar VIP-A2 despues de quitar General-B1.");
        assertCondition(!reservationAfterRemoval.hasSeat("General", "B1"),
                "General-B1 debio salir de la reserva despues del toggle.");

        sleepSilently(2500L);
        assertCondition(client.getActiveReservation(username).isEmpty(),
                "La reserva temporal debio expirar despues del ultimo reinicio de TTL.");

        Zone vip = requireZone("VIP");
        Zone general = requireZone("General");
        assertCondition(vip.findSeatById("A2").getStatus() == SeatStatus.AVAILABLE,
                "VIP-A2 debio liberarse al expirar la reserva.");
        assertCondition(general.findSeatById("B1").getStatus() == SeatStatus.AVAILABLE,
                "General-B1 debio quedar disponible tras haber sido removido.");
    }

    private static void scenarioCancellationReleasesSeats() {
        printHeader("Escenario 3: cancelar libera la reserva completa");

        ConcertBookingClient ownerClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        ConcertBookingClient otherClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        String owner = "cancel-owner";

        assertCondition(ownerClient.toggleSeat(owner, "Preferencial", "A1").successful(),
                "El usuario propietario debio bloquear Preferencial-A1.");
        assertCondition(ownerClient.toggleSeat(owner, "Preferencial", "A2").successful(),
                "El usuario propietario debio bloquear Preferencial-A2.");

        Reservation activeReservation = requireActiveReservation(owner);
        ReservationResult cancelResult = ownerClient.cancelReservation(activeReservation.getReservationId(), owner);
        assertCondition(cancelResult.successful(),
                "La cancelacion debio liberar todos los asientos temporales.");
        assertCondition(ownerClient.getActiveReservation(owner).isEmpty(),
                "Una reserva cancelada no debio permanecer activa para el usuario.");

        Zone preferential = requireZone("Preferencial");
        assertCondition(preferential.findSeatById("A1").getStatus() == SeatStatus.AVAILABLE,
                "Preferencial-A1 debio volver a disponible.");
        assertCondition(preferential.findSeatById("A2").getStatus() == SeatStatus.AVAILABLE,
                "Preferencial-A2 debio volver a disponible.");

        ReservationResult reuseResult = otherClient.toggleSeat("cancel-observer", "Preferencial", "A1");
        assertCondition(reuseResult.successful(),
                "Otro cliente debio poder reutilizar el asiento despues de cancelar.");
        printToggleAttempt(new ToggleAttempt("cancel-observer", "Preferencial", "A1", reuseResult));

        Reservation observerReservation = requireActiveReservation("cancel-observer");
        assertCondition(otherClient.cancelReservation(observerReservation.getReservationId(), "cancel-observer").successful(),
                "La reserva usada para comprobar reutilizacion debio liberarse antes del siguiente escenario.");
    }

    private static void scenarioPurchaseBeforeExpiration() throws Exception {
        printHeader("Escenario 4: confirmar justo antes del vencimiento sin doble venta");

        ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
        String username = "purchase-owner";

        assertCondition(client.toggleSeat(username, "General", "A3").successful(),
                "La reserva base para compra debio bloquear General-A3.");
        assertCondition(client.toggleSeat(username, "General", "A4").successful(),
                "La reserva base para compra debio bloquear General-A4.");

        Reservation reservation = requireActiveReservation(username);
        sleepSilently(TEST_TTL_MILLIS - 700L);

        List<PurchaseAttempt> attempts = runConcurrentPurchaseAttempts(reservation.getReservationId(), username, 3);
        long successCount = attempts.stream().filter(PurchaseAttempt::successful).count();
        assertCondition(successCount == 1L,
                "Solo una confirmacion debio completar la compra antes del vencimiento.");
        assertCondition(client.getActiveReservation(username).isEmpty(),
                "Una reserva comprada no debio seguir apareciendo como activa.");

        Zone general = requireZone("General");
        assertCondition(general.findSeatById("A3").getStatus() == SeatStatus.SOLD,
                "General-A3 debio quedar vendido.");
        assertCondition(general.findSeatById("A4").getStatus() == SeatStatus.SOLD,
                "General-A4 debio quedar vendido.");

        ReservationResult rejectedToggle = client.toggleSeat("late-buyer", "General", "A3");
        assertCondition(!rejectedToggle.successful(),
                "Ningun cliente debio poder bloquear un asiento ya vendido.");

        attempts.forEach(TcpConcurrencySimulation::printPurchaseAttempt);
    }

    private static void scenarioCancellationWhileAnotherClientModifies() throws Exception {
        printHeader("Escenario 4b: cancelar mientras otro cliente intenta modificar");

        ConcertBookingClient ownerClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        String owner = "cancel-race-owner";
        String competitor = "cancel-race-competitor";

        assertCondition(ownerClient.toggleSeat(owner, "General", "B2").successful(),
                "La reserva base debio bloquear General-B2.");
        assertCondition(ownerClient.toggleSeat(owner, "General", "B3").successful(),
                "La reserva base debio bloquear General-B3.");

        Reservation ownerReservation = requireActiveReservation(owner);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        try {
            Future<ReservationResult> cancelFuture = pool.submit(() -> {
                readyLatch.countDown();
                startLatch.await(5, TimeUnit.SECONDS);
                return ownerClient.cancelReservation(ownerReservation.getReservationId(), owner);
            });

            Future<ReservationResult> toggleFuture = pool.submit(() -> {
                ConcertBookingClient competitorClient = new ConcertBookingClient(CLIENT_HOST, PORT);
                readyLatch.countDown();
                startLatch.await(5, TimeUnit.SECONDS);
                return competitorClient.toggleSeat(competitor, "General", "B2");
            });

            assertCondition(readyLatch.await(5, TimeUnit.SECONDS),
                    "No fue posible sincronizar la cancelacion concurrente con el toggle competidor.");
            startLatch.countDown();

            ReservationResult cancelResult = cancelFuture.get(10, TimeUnit.SECONDS);
            ReservationResult toggleResult = toggleFuture.get(10, TimeUnit.SECONDS);
            assertCondition(cancelResult.successful(),
                    "La cancelacion concurrente debio completarse correctamente.");
            assertCondition(ownerClient.getActiveReservation(owner).isEmpty(),
                    "La reserva del propietario no debio seguir activa despues de cancelar.");

            Zone general = requireZone("General");
            Seat seatB2 = general.findSeatById("B2");
            Seat seatB3 = general.findSeatById("B3");
            assertCondition(seatB3.getStatus() == SeatStatus.AVAILABLE,
                    "General-B3 debio liberarse siempre por la cancelacion.");
            assertCondition(seatB2.getStatus() == SeatStatus.AVAILABLE || seatB2.getStatus() == SeatStatus.RESERVED,
                    "General-B2 debio quedar disponible o re-reservado por el competidor, nunca en estado inconsistente.");

            if (toggleResult.successful()) {
                Reservation competitorReservation = requireActiveReservation(competitor);
                assertCondition(competitorReservation.hasSeat("General", "B2"),
                        "Si el competidor gano, su reserva debio contener General-B2.");
                ConcertBookingClient competitorClient = new ConcertBookingClient(CLIENT_HOST, PORT);
                assertCondition(competitorClient.cancelReservation(competitorReservation.getReservationId(), competitor).successful(),
                        "La reserva creada por el competidor debio limpiarse al cerrar el escenario.");
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private static void scenarioZoneSaturationConsistency() {
        printHeader("Escenario 5: saturacion de una zona y consistencia");

        ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
        String[] users = {"sat-user-1", "sat-user-2", "sat-user-3", "sat-user-4", "sat-user-5", "sat-user-6"};
        String[] seats = {"A1", "A2", "A3", "B1", "B2", "B3"};

        for (int index = 0; index < seats.length; index++) {
            ReservationResult result = client.toggleSeat(users[index], "Preferencial", seats[index]);
            assertCondition(result.successful(),
                    "Debio poder bloquearse " + seats[index] + " para saturar la zona Preferencial.");
        }

        Zone preferential = requireZone("Preferencial");
        assertCondition(preferential.getAvailableSeats() == 0,
                "La zona Preferencial debio quedar saturada sin asientos disponibles.");
        assertCondition(preferential.getReservedSeats() == seats.length,
                "La matriz y el conteo reservado debieron coincidir al saturar la zona.");
        assertCondition(preferential.getSemaphoreAvailablePermits() == 0,
                "El semaforo de disponibilidad debio quedar en cero.");

        ReservationResult rejectedToggle = client.toggleSeat("sat-extra", "Preferencial", "B3");
        assertCondition(!rejectedToggle.successful(),
                "Un nuevo clic sobre una zona saturada debio ser rechazado.");

        System.out.println("Estado Preferencial saturada: disponibles=" + preferential.getAvailableSeats()
                + ", reservados=" + preferential.getReservedSeats()
                + ", vendidos=" + preferential.getSoldSeats()
                + ", semaforo=" + preferential.getSemaphoreAvailablePermits());
    }

    private static void scenarioReservationPersistsAcrossReconnect() {
        printHeader("Escenario 6: cerrar y volver a entrar conserva la reserva activa");

        ConcertBookingClient ownerClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        ConcertBookingClient reconnectedClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        ConcertBookingClient otherClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        String owner = "reconnect-owner";

        ReservationResult reserveResult = ownerClient.toggleSeat(owner, "VIP", "B1");
        assertCondition(reserveResult.successful(),
                "La reserva base debio bloquear VIP-B1 antes de cerrar el cliente.");
        Reservation activeReservation = ownerClient.getActiveReservation(owner).orElse(null);
        assertCondition(activeReservation != null,
                "Debio existir una reserva activa antes de simular el cierre del cliente.");

        Reservation recoveredReservation = reconnectedClient.getActiveReservation(owner).orElse(null);
        assertCondition(recoveredReservation != null,
                "La reserva activa debio recuperarse al volver a ingresar con el mismo usuario.");
        assertCondition(activeReservation.getReservationId().equals(recoveredReservation.getReservationId()),
                "La reserva recuperada debio ser la misma reserva activa persistida.");

        Zone vip = requireZone("VIP");
        assertCondition(vip.findSeatById("B1").getStatus() == SeatStatus.RESERVED,
                "VIP-B1 debio seguir reservado mientras el TTL continuara vigente.");

        ReservationResult rejectedToggle = otherClient.toggleSeat("reconnect-observer", "VIP", "B1");
        assertCondition(!rejectedToggle.successful(),
                "Otro cliente no debio ver disponible el asiento mientras la reserva activa siguiera vigente.");

        assertCondition(reconnectedClient.cancelReservation(recoveredReservation.getReservationId(), owner).successful(),
                "La reserva recuperada debio poder cancelarse desde la nueva sesion del usuario.");
    }

    private static void scenarioExplicitReleaseOnExit() {
        printHeader("Escenario 6b: liberacion explicita por salida controlada");

        ConcertBookingClient ownerClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        ConcertBookingClient otherClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        String owner = "exit-owner";

        ReservationResult reserveResult = ownerClient.toggleSeat(owner, "VIP", "B2");
        assertCondition(reserveResult.successful(),
                "El cliente a liberar debio bloquear VIP-B2 antes de salir.");
        assertCondition(ownerClient.getActiveReservation(owner).isPresent(),
                "Debio existir una reserva activa antes de solicitar la liberacion explicita.");

        ownerClient.releaseActiveReservationOnExit(owner);

        assertCondition(ownerClient.getActiveReservation(owner).isEmpty(),
                "La reserva activa debio desaparecer despues de la liberacion explicita.");

        Zone vip = requireZone("VIP");
        assertCondition(vip.findSeatById("B2").getStatus() == SeatStatus.AVAILABLE,
                "VIP-B2 debio quedar disponible despues de la liberacion explicita.");

        ReservationResult reuseResult = otherClient.toggleSeat("exit-observer", "VIP", "B2");
        assertCondition(reuseResult.successful(),
                "Otro cliente debio poder reutilizar el asiento liberado por salida controlada.");
        printToggleAttempt(new ToggleAttempt("exit-observer", "VIP", "B2", reuseResult));

        Reservation observerReservation = requireActiveReservation("exit-observer");
        assertCondition(otherClient.cancelReservation(observerReservation.getReservationId(), "exit-observer").successful(),
                "La reserva usada para comprobar reutilizacion por salida controlada debio liberarse.");
    }

    private static void scenarioAbruptClientCloseResolvedByTtl() {
        printHeader("Escenario 6c: cierre abrupto resuelto por TTL");

        ConcertBookingClient ownerClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        ConcertBookingClient otherClient = new ConcertBookingClient(CLIENT_HOST, PORT);
        String owner = "abrupt-owner";

        ReservationResult reserveResult = ownerClient.toggleSeat(owner, "VIP", "B3");
        assertCondition(reserveResult.successful(),
                "El cliente abrupto debio bloquear VIP-B3 antes de desaparecer.");
        assertCondition(ownerClient.getActiveReservation(owner).isPresent(),
                "La reserva del cliente abrupto debio existir antes de esperar el TTL.");

        sleepSilently(TEST_TTL_MILLIS + 1200L);

        assertCondition(ownerClient.getActiveReservation(owner).isEmpty(),
                "El TTL debio limpiar la reserva activa del cliente abrupto.");

        Zone vip = requireZone("VIP");
        assertCondition(vip.findSeatById("B3").getStatus() == SeatStatus.AVAILABLE,
                "VIP-B3 debio liberarse automaticamente tras el cierre abrupto y el TTL.");

        ReservationResult reuseResult = otherClient.toggleSeat("abrupt-observer", "VIP", "B3");
        assertCondition(reuseResult.successful(),
                "Otro cliente debio poder reutilizar el asiento despues de la liberacion por TTL.");
        Reservation observerReservation = requireActiveReservation("abrupt-observer");
        assertCondition(otherClient.cancelReservation(observerReservation.getReservationId(), "abrupt-observer").successful(),
                "La reserva usada para comprobar reutilizacion por TTL debio limpiarse.");
    }

    private static void scenarioStructuredLogs() {
        printHeader("Escenario 7: validacion de logs estructurados");

        List<LogEntry> logs = new ConcertBookingClient(CLIENT_HOST, PORT).getLogs();
        LogEntry seatToggleSelect = findFirstLogByOperation(logs, "SEAT_TOGGLE_SELECT");
        LogEntry reservationRelease = findFirstSeatReleaseLog(logs);
        LogEntry clientExitRelease = findFirstLogByOperation(logs, "CLIENT_EXIT_RELEASE");

        assertCondition(seatToggleSelect != null,
                "La bitacora debio contener al menos un log estructurado de SEAT_TOGGLE_SELECT.");
        assertCondition(!seatToggleSelect.getTimestamp().isBlank(),
                "El log de seleccion debio incluir timestamp.");
        assertCondition(!seatToggleSelect.getThreadName().isBlank(),
                "El log de seleccion debio incluir el hilo.");
        assertCondition(!seatToggleSelect.getClient().isBlank(),
                "El log de seleccion debio incluir el cliente.");
        assertCondition(!seatToggleSelect.getZone().isBlank(),
                "El log de seleccion debio incluir la zona.");
        assertCondition(!seatToggleSelect.getSeatId().isBlank(),
                "El log de seleccion debio incluir el asiento.");
        assertCondition(!seatToggleSelect.getNewStatus().isBlank(),
                "El log de seleccion debio incluir el nuevo estado.");
        assertCondition(!seatToggleSelect.getResult().isBlank(),
                "El log de seleccion debio incluir el resultado.");

        assertCondition(reservationRelease != null,
                "La bitacora debio contener un log estructurado de liberacion de reserva.");
        assertCondition("AVAILABLE".equals(reservationRelease.getNewStatus()),
                "La liberacion de reserva debio dejar registro del nuevo estado AVAILABLE.");

        assertCondition(clientExitRelease != null,
                "La bitacora debio contener un log especifico de liberacion por cierre del cliente.");
        assertCondition("CLIENT_EXIT_RELEASE".equals(clientExitRelease.getOperation()),
                "El log de cierre del cliente debio conservar la operacion estructurada.");

        System.out.println("Logs estructurados validados: "
                + seatToggleSelect.getOperation() + ", "
                + reservationRelease.getOperation() + ", "
                + clientExitRelease.getOperation());
    }

    private static void scenarioStartupCleanup() {
        printHeader("Escenario 8: recuperacion de arranque con reservas vigentes y expiradas");

        ConcurrentLog startupLog = ConcurrentLog.inMemory();
        Zone startupZone = Zone.create("General", 1, 2);
        String activeReservationId = "RES-STARTUP-ACTIVE";
        String expiredReservationId = "RES-STARTUP-EXPIRED";
        Instant now = Instant.now();
        String activeCreatedAt = now.minusSeconds(20).toString();
        String activeExpiresAt = now.plusSeconds(45).toString();
        String expiredCreatedAt = now.minusSeconds(120).toString();
        String expiredExpiresAt = now.minusSeconds(60).toString();

        Seat expiredReservedSeat = startupZone.findSeatById("A2");
        boolean reserved = expiredReservedSeat.reserve("expired-user", expiredReservationId, expiredCreatedAt);
        assertCondition(reserved, "El asiento expirado del escenario de arranque debio poder reservarse.");

        Reservation activeReservation = new Reservation(
                activeReservationId,
                "startup-user",
                "General",
                List.of("A1"),
                Map.of("General", List.of("A1")),
                ReservationStatus.ACTIVE,
                activeCreatedAt,
                activeExpiresAt,
                TimeUnit.MINUTES.toMillis(1)
        );

        Reservation expiredReservation = new Reservation(
                expiredReservationId,
                "expired-user",
                "General",
                List.of("A2"),
                Map.of("General", List.of("A2")),
                ReservationStatus.ACTIVE,
                expiredCreatedAt,
                expiredExpiresAt,
                TEST_TTL_MILLIS
        );

        ReservationManager startupManager = new ReservationManager(
                List.of(startupZone),
                List.of(activeReservation, expiredReservation),
                startupLog,
                TEST_TTL_MILLIS
        );

        try {
            Zone recoveredZone = startupManager.getZoneSnapshot("General")
                    .orElseThrow(() -> new IllegalStateException("La zona de recuperacion no fue encontrada."));
            Reservation recoveredReservation = startupManager.findActiveReservationByUsername("startup-user").orElse(null);
            assertCondition(recoveredReservation != null,
                    "El arranque debio recuperar la reserva activa cuyo TTL seguia vigente.");
            assertCondition(activeReservationId.equals(recoveredReservation.getReservationId()),
                    "La reserva recuperada debio mantener el mismo identificador persistido.");
            assertCondition(recoveredZone.findSeatById("A1").getStatus() == SeatStatus.RESERVED,
                    "El arranque debio volver a marcar A1 como reservado para la reserva activa.");
            assertCondition(recoveredZone.findSeatById("A2").getStatus() == SeatStatus.AVAILABLE,
                    "El arranque debio liberar los asientos pertenecientes a reservas expiradas.");
            assertCondition(startupManager.findActiveReservationByUsername("expired-user").isEmpty(),
                    "Las reservas vencidas no debieron recuperarse como si siguieran activas.");

            LogEntry startupCleanupLog = findFirstLogByOperation(startupLog.getEntriesNewestFirst(), "STARTUP_CLEANUP");
            assertCondition(startupCleanupLog != null,
                    "La recuperacion de arranque debio registrarse en la bitacora.");

            System.out.println("Startup recovery validado: A1=" + recoveredZone.findSeatById("A1").getStatus()
                    + ", A2=" + recoveredZone.findSeatById("A2").getStatus()
                    + ", reservaActiva=" + startupManager.findActiveReservationByUsername("startup-user").isPresent());
        } finally {
            startupManager.close();
        }
    }

    private static List<ToggleAttempt> runConcurrentToggleAttempts(
            String zoneName,
            String seatId,
            List<String> usernames) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(usernames.size());
        CountDownLatch readyLatch = new CountDownLatch(usernames.size());
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<ToggleAttempt>> futures = new ArrayList<>();

        try {
            for (String username : usernames) {
                futures.add(pool.submit(createToggleTask(username, zoneName, seatId, readyLatch, startLatch)));
            }

            boolean allReady = readyLatch.await(5, TimeUnit.SECONDS);
            assertCondition(allReady, "No todos los clientes del toggle quedaron listos a tiempo.");
            startLatch.countDown();

            List<ToggleAttempt> attempts = new ArrayList<>();
            for (Future<ToggleAttempt> future : futures) {
                attempts.add(getToggleFutureResult(future));
            }
            return attempts;
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private static Callable<ToggleAttempt> createToggleTask(
            String username,
            String zoneName,
            String seatId,
            CountDownLatch readyLatch,
            CountDownLatch startLatch) {
        return () -> {
            ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
            readyLatch.countDown();
            startLatch.await(5, TimeUnit.SECONDS);
            ReservationResult result = client.toggleSeat(username, zoneName, seatId);
            return new ToggleAttempt(username, zoneName, seatId, result);
        };
    }

    private static List<PurchaseAttempt> runConcurrentPurchaseAttempts(
            String reservationId,
            String username,
            int contenders) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(contenders);
        CountDownLatch readyLatch = new CountDownLatch(contenders);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<PurchaseAttempt>> futures = new ArrayList<>();

        try {
            for (int index = 0; index < contenders; index++) {
                final int attemptNumber = index + 1;
                futures.add(pool.submit(() -> {
                    ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    ReservationResult result = client.confirmPurchase(reservationId, username);
                    return new PurchaseAttempt(attemptNumber, result);
                }));
            }

            boolean allReady = readyLatch.await(5, TimeUnit.SECONDS);
            assertCondition(allReady, "No todos los compradores concurrentes quedaron listos a tiempo.");
            startLatch.countDown();

            List<PurchaseAttempt> attempts = new ArrayList<>();
            for (Future<PurchaseAttempt> future : futures) {
                attempts.add(getPurchaseFutureResult(future));
            }
            return attempts;
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private static ToggleAttempt getToggleFutureResult(Future<ToggleAttempt> future) throws Exception {
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new IllegalStateException("Una tarea concurrente de toggle fallo: " + cause.getMessage(), cause);
        }
    }

    private static PurchaseAttempt getPurchaseFutureResult(Future<PurchaseAttempt> future) throws Exception {
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new IllegalStateException("Una compra concurrente fallo: " + cause.getMessage(), cause);
        }
    }

    private static Reservation requireActiveReservation(String username) {
        return new ConcertBookingClient(CLIENT_HOST, PORT)
                .getActiveReservation(username)
                .orElseThrow(() -> new IllegalStateException("No se encontro la reserva activa de " + username + "."));
    }

    private static LogEntry findFirstLogByOperation(List<LogEntry> logs, String operation) {
        for (LogEntry entry : logs) {
            if (operation.equals(entry.getOperation())) {
                return entry;
            }
        }
        return null;
    }

    private static LogEntry findFirstSeatReleaseLog(List<LogEntry> logs) {
        for (LogEntry entry : logs) {
            if ("RESERVATION_RELEASE".equals(entry.getOperation())
                    && "AVAILABLE".equals(entry.getNewStatus())
                    && !entry.getSeatId().isBlank()) {
                return entry;
            }
        }
        return null;
    }

    private static Zone requireZone(String zoneName) {
        return new ConcertBookingClient(CLIENT_HOST, PORT)
                .getZone(zoneName)
                .orElseThrow(() -> new IllegalStateException("La zona " + zoneName + " no fue encontrada."));
    }

    private static void printRecentLogs(List<LogEntry> logs) {
        printHeader("Bitacora reciente");
        int limit = Math.min(10, logs.size());
        for (int index = 0; index < limit; index++) {
            LogEntry entry = logs.get(index);
            System.out.println(entry.getDate() + " " + entry.getTime() + " | " + entry.getAction());
        }
        System.out.println("total_logs=" + logs.size());
    }

    private static void printToggleAttempt(ToggleAttempt attempt) {
        String reservationId = attempt.reservation() == null ? "-" : attempt.reservation().getReservationId();
        System.out.println((attempt.successful() ? "OK" : "FAIL")
                + " | user=" + attempt.username()
                + " | zone=" + attempt.zoneName()
                + " | seat=" + attempt.seatId()
                + " | reservation=" + reservationId
                + " | message=" + attempt.message());
    }

    private static void printPurchaseAttempt(PurchaseAttempt attempt) {
        String reservationId = attempt.reservation() == null ? "-" : attempt.reservation().getReservationId();
        System.out.println((attempt.successful() ? "OK" : "FAIL")
                + " | purchase-attempt=" + attempt.attemptNumber()
                + " | reservation=" + reservationId
                + " | message=" + attempt.message());
    }

    private static void printHeader(String title) {
        System.out.println();
        System.out.println("[" + LocalTime.now().format(TIME_FORMAT) + "] " + title);
    }

    private static void assertCondition(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private static void sleepSilently(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private record ToggleAttempt(String username, String zoneName, String seatId, ReservationResult result) {

        private boolean successful() {
            return result.successful();
        }

        private String message() {
            return result.message();
        }

        private Reservation reservation() {
            return result.reservation();
        }
    }

    private record PurchaseAttempt(int attemptNumber, ReservationResult result) {

        private boolean successful() {
            return result.successful();
        }

        private Reservation reservation() {
            return result.reservation();
        }

        private String message() {
            return result.message();
        }
    }
}
