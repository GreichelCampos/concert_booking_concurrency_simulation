package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simulacion local sin TCP para observar la concurrencia del ReservationManager.
 * Genera evidencia en consola y en un archivo de texto.
 */
public class ConcurrentReservationSimulation {

    private static final long DEMO_TTL_MILLIS = TimeUnit.SECONDS.toMillis(8);
    private static final long ACTION_DELAY_MILLIS = 1200L;
    private static final Path EVIDENCE_FILE = Paths.get("logs", "concurrent_reservation_evidence.log");
    private static final DateTimeFormatter EVIDENCE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    public static void main(String[] args) throws Exception {
        EvidenceCollector evidence = new EvidenceCollector();
        ConcurrentLog demoLog = ConcurrentLog.inMemory();
        ReservationManager manager = new ReservationManager(
                List.of(Zone.create("VIP", 3, 4)),
                List.of(),
                demoLog,
                DEMO_TTL_MILLIS
        );

        ExecutorService clientPool = Executors.newFixedThreadPool(4, namedFactory("demo-client-"));
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<?>> runningActors = new ArrayList<>();

        try {
            // La simulacion separa los escenarios para que la evidencia quede clara.
            evidence.record("SISTEMA", "INICIO",
                    "Simulacion concurrente iniciada con TTL=" + DEMO_TTL_MILLIS + " ms.");
            printSection("Escenario 1 - Dos usuarios intentan reservar el mismo asiento");
            evidence.record("SISTEMA", "ESCENARIO",
                    "Dos usuarios intentan reservar el asiento A1 al mismo tiempo.");

            runningActors.add(clientPool.submit(createReservationActor(
                    "Ana",
                    "VIP",
                    List.of("A1", "A2"),
                    manager,
                    evidence,
                    readyLatch,
                    startLatch
            )));
            runningActors.add(clientPool.submit(createReservationActor(
                    "Luis",
                    "VIP",
                    List.of("A1"),
                    manager,
                    evidence,
                    readyLatch,
                    startLatch
            )));

            waitForActorsReady(readyLatch, evidence);
            evidence.record("SISTEMA", "INICIO_CONJUNTO",
                    "Los usuarios estan listos. Se inicia la reserva al mismo tiempo.");
            startLatch.countDown();
            waitForActors(runningActors, evidence);

            runPurchaseScenario(manager, evidence);
            runCancellationScenario(manager, evidence);
            evidence.record("SISTEMA", "ESPERA_TTL",
                    "Se espera la expiracion automatica para reutilizar A1.");
            sleepSilently(DEMO_TTL_MILLIS + 1000);

            printSection("Escenario 4 - Uso del asiento despues de vencer la reserva");
            evidence.record("SISTEMA", "ESCENARIO",
                    "Se intenta reservar A1 despues de que vence la reserva anterior.");
            evidence.record("Pedro", "INTENTO_RESERVA",
                    "Solicita VIP [A1] despues de la expiracion automatica.");
            ReservationResult pedroResult = manager.reserveSeats("Pedro", "VIP", List.of("A1"), DEMO_TTL_MILLIS);
            logReservationResult(evidence, "Pedro", List.of("A1"), pedroResult);

            Zone finalZone = manager.getZoneSnapshot("VIP").orElseThrow();
            String zoneSummary = buildZoneSummary(finalZone);
            String seatSummary = buildSeatStatusSummary(finalZone, List.of("A1", "A2", "B1", "B2", "C1", "C2"));
            evidence.record("SISTEMA", "ESTADO_FINAL", zoneSummary);
            evidence.record("SISTEMA", "ASIENTOS_CLAVE", seatSummary);

            printSection("Estado final de la zona VIP");
            System.out.println(zoneSummary);
            System.out.println(seatSummary);

            printSection("Registro de acciones del sistema");
            List<LogEntry> businessLogs = demoLog.getEntries();
            businessLogs.forEach(entry -> System.out.println(formatLogEntry(entry)));

            writeEvidenceFile(evidence, finalZone, businessLogs);
        } finally {
            manager.close();
            clientPool.shutdown();
            clientPool.awaitTermination(15, TimeUnit.SECONDS);
            if (!clientPool.isTerminated()) {
                clientPool.shutdownNow();
            }
        }
    }

    private static Runnable createReservationActor(
            String actor,
            String zoneName,
            List<String> seatIds,
            ReservationManager manager,
            EvidenceCollector evidence,
            CountDownLatch readyLatch,
            CountDownLatch startLatch) {
        return () -> {
            evidence.record(actor, "LISTO",
                    "Queda listo para competir por " + zoneName + " " + seatIds + ".");
            readyLatch.countDown();

            try {
                startLatch.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                evidence.record(actor, "INTERRUMPIDO", "No logro esperar la salida sincronizada.");
                return;
            }

            // Todos intentan reservar cuando se les da inicio al mismo tiempo.
            evidence.record(actor, "INTENTO_RESERVA",
                    "Solicita " + zoneName + " " + seatIds + ".");
            ReservationResult reservationResult = manager.reserveSeats(actor, zoneName, seatIds, DEMO_TTL_MILLIS);
            logReservationResult(evidence, actor, seatIds, reservationResult);
        };
    }

    private static void runPurchaseScenario(ReservationManager manager, EvidenceCollector evidence) {
        printSection("Escenario 2 - Compra exitosa");
        evidence.record("SISTEMA", "ESCENARIO",
                "Inicio del escenario de compra exitosa.");

        evidence.record("Marta", "INTENTO_RESERVA",
                "Solicita VIP [B1, B2] para confirmar una compra.");
        ReservationResult reservationResult = manager.reserveSeats("Marta", "VIP", List.of("B1", "B2"), DEMO_TTL_MILLIS);
        logReservationResult(evidence, "Marta", List.of("B1", "B2"), reservationResult);

        if (!reservationResult.successful() || reservationResult.reservation() == null) {
            evidence.record("Marta", "COMPRA_OMITIDA",
                    "No se pudo completar la compra porque la reserva base fallo.");
            return;
        }

        String reservationId = reservationResult.reservation().getReservationId();
        evidence.record("Marta", "ESPERA_COMPRA",
                "Espera " + ACTION_DELAY_MILLIS + " ms antes de comprar " + reservationId + ".");
        sleepSilently(ACTION_DELAY_MILLIS);

        evidence.record("Marta", "INTENTO_COMPRA",
                "Confirma la compra de la reserva " + reservationId + ".");
        ReservationResult purchaseResult = manager.confirmPurchase(reservationId, "Marta");
        logPurchaseResult(evidence, "Marta", purchaseResult);
    }

    private static void runCancellationScenario(ReservationManager manager, EvidenceCollector evidence) {
        printSection("Escenario 3 - Cancelacion manual");
        evidence.record("SISTEMA", "ESCENARIO",
                "Inicio del escenario de cancelacion manual.");

        evidence.record("Carla", "INTENTO_RESERVA",
                "Solicita VIP [C1, C2] para luego cancelar.");
        ReservationResult reservationResult = manager.reserveSeats("Carla", "VIP", List.of("C1", "C2"), DEMO_TTL_MILLIS);
        logReservationResult(evidence, "Carla", List.of("C1", "C2"), reservationResult);

        if (!reservationResult.successful() || reservationResult.reservation() == null) {
            evidence.record("Carla", "CANCELACION_OMITIDA",
                    "No se pudo cancelar porque la reserva base fallo.");
            return;
        }

        String reservationId = reservationResult.reservation().getReservationId();
        evidence.record("Carla", "ESPERA_CANCELACION",
                "Espera " + ACTION_DELAY_MILLIS + " ms antes de cancelar " + reservationId + ".");
        sleepSilently(ACTION_DELAY_MILLIS);

        evidence.record("Carla", "INTENTO_CANCELACION",
                "Cancela la reserva " + reservationId + ".");
        ReservationResult cancellationResult = manager.cancelReservation(reservationId, "Carla");
        logCancellationResult(evidence, "Carla", cancellationResult);
    }

    private static void waitForActorsReady(CountDownLatch readyLatch, EvidenceCollector evidence)
            throws InterruptedException {
        evidence.record("SISTEMA", "SINCRONIZACION",
                "Esperando a que los 2 usuarios queden listos.");
        boolean allReady = readyLatch.await(5, TimeUnit.SECONDS);
        if (!allReady) {
            throw new IllegalStateException("No todos los usuarios quedaron listos a tiempo.");
        }
    }

    private static void waitForActors(List<Future<?>> runningActors, EvidenceCollector evidence) throws Exception {
        for (Future<?> actorTask : runningActors) {
            try {
                actorTask.get(15, TimeUnit.SECONDS);
            } catch (Exception ex) {
                evidence.record("SISTEMA", "ERROR_ACTOR",
                        "Una tarea concurrente fallo: " + ex.getMessage());
                throw ex;
            }
        }
    }

    private static void logReservationResult(
            EvidenceCollector evidence,
            String actor,
            List<String> seatIds,
            ReservationResult result) {
        String reservationId = result.reservation() == null ? "-" : result.reservation().getReservationId();
        String outcome = result.successful() ? "OK" : "FAIL";
        evidence.record(actor, "RESULTADO_RESERVA",
                "resultado=" + outcome
                + ", asientos=" + seatIds
                + ", reserva=" + reservationId
                + ", mensaje=" + result.message());
    }

    private static void logPurchaseResult(EvidenceCollector evidence, String actor, ReservationResult result) {
        String reservationId = result.reservation() == null ? "-" : result.reservation().getReservationId();
        String outcome = result.successful() ? "OK" : "FAIL";
        evidence.record(actor, "RESULTADO_COMPRA",
                "resultado=" + outcome
                + ", reserva=" + reservationId
                + ", mensaje=" + result.message());
    }

    private static void logCancellationResult(EvidenceCollector evidence, String actor, ReservationResult result) {
        String reservationId = result.reservation() == null ? "-" : result.reservation().getReservationId();
        String outcome = result.successful() ? "OK" : "FAIL";
        evidence.record(actor, "RESULTADO_CANCELACION",
                "resultado=" + outcome
                + ", reserva=" + reservationId
                + ", mensaje=" + result.message());
    }

    private static ThreadFactory namedFactory(String prefix) {
        AtomicInteger sequence = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + sequence.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        };
    }

    private static String buildZoneSummary(Zone zone) {
        return zone.getName()
                + " -> disponibles=" + zone.getAvailableSeats()
                + ", reservados=" + zone.getReservedSeats()
                + ", vendidos=" + zone.getSoldSeats()
                + ", semaforo=" + zone.getSemaphoreAvailablePermits()
                + ", semaforoCoherente=" + zone.isAvailabilitySemaphoreConsistent();
    }

    private static String buildSeatStatusSummary(Zone zone, List<String> seatIds) {
        List<String> states = new ArrayList<>();
        for (String seatId : seatIds) {
            Seat seat = zone.findSeatById(seatId);
            states.add(seatId + "=" + seat.getStatus()
                    + "(reserva=" + (seat.getReservationId() == null ? "-" : seat.getReservationId()) + ")");
        }
        return "Asientos clave -> " + String.join(", ", states);
    }

    private static String formatLogEntry(LogEntry entry) {
        return entry.getDate() + " " + entry.getTime() + " | " + entry.getAction();
    }

    private static void printSection(String title) {
        System.out.println();
        System.out.println(title + ":");
    }

    private static void writeEvidenceFile(
            EvidenceCollector evidence,
            Zone finalZone,
            List<LogEntry> businessLogs) throws Exception {
        List<String> reportLines = new ArrayList<>();
        reportLines.add("ConcurrentReservationSimulation");
        reportLines.add("TTL=" + DEMO_TTL_MILLIS + " ms");
        reportLines.add("");
        reportLines.add("=== Pasos de la prueba ===");
        reportLines.addAll(evidence.snapshot());
        reportLines.add("");
        reportLines.add("=== Estado final ===");
        reportLines.add(buildZoneSummary(finalZone));
        reportLines.add(buildSeatStatusSummary(finalZone, List.of("A1", "A2", "B1", "B2", "C1", "C2")));
        reportLines.add("");
        reportLines.add("=== Registro de acciones del sistema ===");
        for (LogEntry entry : businessLogs) {
            reportLines.add(formatLogEntry(entry));
        }

        // Se guarda un resumen para usarlo como evidencia de la prueba.
        Files.write(EVIDENCE_FILE, reportLines, StandardCharsets.UTF_8);

        System.out.println();
        System.out.println("Evidencia guardada en: " + EVIDENCE_FILE.toAbsolutePath());
    }

    private static void sleepSilently(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class EvidenceCollector {

        private final List<String> lines = Collections.synchronizedList(new ArrayList<>());

        private void record(String actor, String action, String details) {
            String line = "[" + LocalDateTime.now().format(EVIDENCE_TIME_FORMAT) + "] "
                    + "[" + Thread.currentThread().getName() + "] "
                    + actor + " | " + action + " | " + details;
            lines.add(line);
            System.out.println(line);
        }

        private List<String> snapshot() {
            synchronized (lines) {
                return new ArrayList<>(lines);
            }
        }
    }
}
