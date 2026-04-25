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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Simulacion de prueba para validar el comportamiento concurrente por TCP.
 * Ejecuta varios clientes al mismo tiempo y verifica que no se dupliquen
 * reservas ni compras.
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
                        Zone.create("VIP", 2, 5),
                        Zone.create("GENERAL", 2, 5)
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
            scenarioSameSeatContention();
            scenarioOverlappingMultiSeatReservations();
            scenarioTtlExpirationAndReuse();
            scenarioConcurrentPurchaseRace();
            printRecentLogs(new ConcertBookingClient(CLIENT_HOST, PORT).getLogs());
            printHeader("Resultado final");
            System.out.println("tcp_concurrency=OK");
        } finally {
            server.stop();
        }
    }

    private static void scenarioSameSeatContention() throws Exception {
        printHeader("Escenario 1: competencia por el mismo asiento");

        List<ReserveAttempt> attempts = runConcurrentReserveAttempts(
                "VIP",
                List.of(
                        List.of("A1"),
                        List.of("A1"),
                        List.of("A1"),
                        List.of("A1"),
                        List.of("A1"),
                        List.of("A1")
                ),
                "same-seat-user-"
        );

        long successCount = attempts.stream().filter(ReserveAttempt::successful).count();
        assertCondition(successCount == 1L,
                "Solo un cliente debe reservar A1, pero hubo " + successCount + " exitos.");

        Zone vip = requireZone("VIP");
        assertCondition(vip.findSeatById("A1").getStatus() == SeatStatus.RESERVED,
                "El asiento A1 debio quedar reservado.");
        assertCondition(vip.getReservedSeats() == 1,
                "La zona VIP debio tener exactamente 1 asiento reservado y tiene " + vip.getReservedSeats() + ".");

        attempts.forEach(TcpConcurrencySimulation::printAttempt);
        System.out.println("Estado VIP tras escenario 1: disponibles=" + vip.getAvailableSeats()
                + ", reservados=" + vip.getReservedSeats()
                + ", vendidos=" + vip.getSoldSeats());
    }

    private static void scenarioOverlappingMultiSeatReservations() throws Exception {
        printHeader("Escenario 2: reservas multi-asiento con traslape");

        Zone vipBefore = requireZone("VIP");
        int reservedBefore = vipBefore.getReservedSeats();

        List<ReserveAttempt> attempts = runConcurrentReserveAttempts(
                "VIP",
                List.of(
                        List.of("A2", "A3"),
                        List.of("A3", "A4"),
                        List.of("A4", "A5"),
                        List.of("A2", "A5"),
                        List.of("B1", "B2")
                ),
                "overlap-user-"
        );

        Set<String> reservedSeatsBySuccessfulReservations = new LinkedHashSet<>();
        for (ReserveAttempt attempt : attempts) {
            if (!attempt.successful()) {
                continue;
            }
            for (String seatId : attempt.seatIds()) {
                boolean added = reservedSeatsBySuccessfulReservations.add(seatId);
                assertCondition(added,
                        "El asiento " + seatId + " aparecio en dos reservas exitosas distintas.");
            }
        }

        assertCondition(!reservedSeatsBySuccessfulReservations.isEmpty(),
                "Al menos una reserva multi-asiento debio completar con exito.");

        Zone vipAfter = requireZone("VIP");
        int expectedReservedSeats = reservedBefore + reservedSeatsBySuccessfulReservations.size();
        assertCondition(vipAfter.getReservedSeats() == expectedReservedSeats,
                "La zona VIP debio reflejar " + expectedReservedSeats
                + " asientos reservados, pero tiene " + vipAfter.getReservedSeats() + ".");

        attempts.forEach(TcpConcurrencySimulation::printAttempt);
        System.out.println("Asientos reservados con exito en escenario 2: " + reservedSeatsBySuccessfulReservations);
        System.out.println("Estado VIP tras escenario 2: disponibles=" + vipAfter.getAvailableSeats()
                + ", reservados=" + vipAfter.getReservedSeats()
                + ", vendidos=" + vipAfter.getSoldSeats());
    }

    private static void scenarioTtlExpirationAndReuse() {
        printHeader("Escenario 3: expiracion TTL y reutilizacion");

        ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
        String firstUser = "ttl-owner";
        String secondUser = "ttl-reuser";

        ReservationResult firstReservation = client.reserveSeats(firstUser, "GENERAL", List.of("A1"));
        assertCondition(firstReservation.successful(),
                "La primera reserva TTL debio crearse correctamente.");
        printAttempt(new ReserveAttempt(firstUser, List.of("A1"), firstReservation));

        sleepSilently(TEST_TTL_MILLIS + 1500L);

        ReservationResult secondReservation = client.reserveSeats(secondUser, "GENERAL", List.of("A1"));
        assertCondition(secondReservation.successful(),
                "El asiento GENERAL-A1 debio liberarse tras el TTL para un nuevo cliente.");
        printAttempt(new ReserveAttempt(secondUser, List.of("A1"), secondReservation));

        Optional<Reservation> firstActiveReservation = client.getActiveReservation(firstUser);
        assertCondition(firstActiveReservation.isEmpty(),
                "La reserva original del escenario TTL debio expirar.");

        Zone general = requireZone("GENERAL");
        assertCondition(general.findSeatById("A1").getStatus() == SeatStatus.RESERVED,
                "El asiento GENERAL-A1 debio quedar reservado por el segundo cliente.");
        assertCondition(general.getReservedSeats() == 1,
                "La zona GENERAL debio tener exactamente 1 asiento reservado tras reutilizar A1.");

        System.out.println("Estado GENERAL tras escenario 3: disponibles=" + general.getAvailableSeats()
                + ", reservados=" + general.getReservedSeats()
                + ", vendidos=" + general.getSoldSeats());
    }

    private static void scenarioConcurrentPurchaseRace() throws Exception {
        printHeader("Escenario 4: competencia por confirmar la misma compra");

        ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
        ReservationResult reservationResult = client.reserveSeats("purchase-owner", "GENERAL", List.of("A2", "A3"));
        assertCondition(reservationResult.successful() && reservationResult.reservation() != null,
                "La reserva base para la compra concurrente debio crearse.");

        String reservationId = reservationResult.reservation().getReservationId();
        Zone generalBefore = requireZone("GENERAL");
        int soldBefore = generalBefore.getSoldSeats();
        int reservedBefore = generalBefore.getReservedSeats();

        List<PurchaseAttempt> attempts = runConcurrentPurchaseAttempts(reservationId, "purchase-owner", 4);
        long successCount = attempts.stream().filter(PurchaseAttempt::successful).count();

        assertCondition(successCount == 1L,
                "Solo una confirmacion de compra debio completarse, pero hubo " + successCount + " exitos.");

        Zone generalAfter = requireZone("GENERAL");
        assertCondition(generalAfter.getSoldSeats() == soldBefore + 2,
                "La zona GENERAL debio incrementar vendidos en 2 tras la compra ganadora.");
        assertCondition(generalAfter.getReservedSeats() == reservedBefore - 2,
                "La zona GENERAL debio reducir reservados en 2 tras la compra ganadora.");
        assertCondition(generalAfter.findSeatById("A2").getStatus() == SeatStatus.SOLD,
                "El asiento A2 debio quedar vendido.");
        assertCondition(generalAfter.findSeatById("A3").getStatus() == SeatStatus.SOLD,
                "El asiento A3 debio quedar vendido.");

        attempts.forEach(TcpConcurrencySimulation::printPurchaseAttempt);
        System.out.println("Estado GENERAL tras escenario 4: disponibles=" + generalAfter.getAvailableSeats()
                + ", reservados=" + generalAfter.getReservedSeats()
                + ", vendidos=" + generalAfter.getSoldSeats());
    }

    private static List<ReserveAttempt> runConcurrentReserveAttempts(
            String zoneName,
            List<List<String>> seatGroups,
            String usernamePrefix) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(seatGroups.size());
        CountDownLatch readyLatch = new CountDownLatch(seatGroups.size());
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<ReserveAttempt>> futures = new ArrayList<>();

        try {
            // readyLatch espera a que todos los clientes esten preparados y
            // startLatch los suelta juntos para provocar competencia real.
            for (int index = 0; index < seatGroups.size(); index++) {
                final int userNumber = index + 1;
                final List<String> seatIds = new ArrayList<>(seatGroups.get(index));
                futures.add(pool.submit(createReserveTask(
                        usernamePrefix + userNumber,
                        zoneName,
                        seatIds,
                        readyLatch,
                        startLatch
                )));
            }

            boolean allReady = readyLatch.await(5, TimeUnit.SECONDS);
            assertCondition(allReady, "No todos los clientes de prueba quedaron listos a tiempo.");
            startLatch.countDown();

            List<ReserveAttempt> attempts = new ArrayList<>();
            for (Future<ReserveAttempt> future : futures) {
                attempts.add(getFutureResult(future));
            }
            return attempts;
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private static Callable<ReserveAttempt> createReserveTask(
            String username,
            String zoneName,
            List<String> seatIds,
            CountDownLatch readyLatch,
            CountDownLatch startLatch) {
        return () -> {
            ConcertBookingClient client = new ConcertBookingClient(CLIENT_HOST, PORT);
            readyLatch.countDown();
            startLatch.await(5, TimeUnit.SECONDS);
            ReservationResult result = client.reserveSeats(username, zoneName, seatIds);
            return new ReserveAttempt(username, seatIds, result);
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
            // Varias confirmaciones apuntan a la misma reserva; solo una debe
            // convertir los asientos a vendidos.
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

    private static ReserveAttempt getFutureResult(Future<ReserveAttempt> future) throws Exception {
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new IllegalStateException("Una tarea concurrente fallo: " + cause.getMessage(), cause);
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

    private static Zone requireZone(String zoneName) {
        return new ConcertBookingClient(CLIENT_HOST, PORT)
                .getZone(zoneName)
                .orElseThrow(() -> new IllegalStateException("La zona " + zoneName + " no fue encontrada."));
    }

    private static void printRecentLogs(List<LogEntry> logs) {
        printHeader("Bitacora reciente");
        int limit = Math.min(8, logs.size());
        for (int index = 0; index < limit; index++) {
            LogEntry entry = logs.get(index);
            System.out.println(entry.getDate() + " " + entry.getTime() + " | " + entry.getAction());
        }
        System.out.println("total_logs=" + logs.size());
    }

    private static void printAttempt(ReserveAttempt attempt) {
        String reservationId = attempt.reservation() == null ? "-" : attempt.reservation().getReservationId();
        String outcome = attempt.successful() ? "OK" : "FAIL";
        System.out.println(outcome
                + " | user=" + attempt.username()
                + " | seats=" + attempt.seatIds()
                + " | reservation=" + reservationId
                + " | message=" + attempt.message());
    }

    private static void printPurchaseAttempt(PurchaseAttempt attempt) {
        String reservationId = attempt.reservation() == null ? "-" : attempt.reservation().getReservationId();
        String outcome = attempt.successful() ? "OK" : "FAIL";
        System.out.println(outcome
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

    private static final class ReserveAttempt {

        private final String username;
        private final List<String> seatIds;
        private final ReservationResult result;

        private ReserveAttempt(String username, List<String> seatIds, ReservationResult result) {
            this.username = username;
            this.seatIds = new ArrayList<>(seatIds);
            this.result = result;
        }

        private String username() {
            return username;
        }

        private List<String> seatIds() {
            return new ArrayList<>(seatIds);
        }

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

    private static final class PurchaseAttempt {

        private final int attemptNumber;
        private final ReservationResult result;

        private PurchaseAttempt(int attemptNumber, ReservationResult result) {
            this.attemptNumber = attemptNumber;
            this.result = result;
        }

        private int attemptNumber() {
            return attemptNumber;
        }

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
}
