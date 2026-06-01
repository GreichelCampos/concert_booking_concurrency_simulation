package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import cr.ac.una.concurrentconcertbookingsystem.network.TcpConnectionSettings;
import cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.service.UserManager;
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
            scenarioPurchaseBeforeExpiration();
            scenarioZoneSaturationConsistency();
            printRecentLogs(new ConcertBookingClient(CLIENT_HOST, PORT).getLogs());
            printHeader("Resultado final");
            System.out.println("tcp_concurrency=OK");
        } finally {
            server.stop();
        }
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
