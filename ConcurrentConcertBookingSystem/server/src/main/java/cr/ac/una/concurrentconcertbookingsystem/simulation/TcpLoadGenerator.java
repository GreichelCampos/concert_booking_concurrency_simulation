package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.TcpConnectionSettings;
import cr.ac.una.concurrentconcertbookingsystem.service.AppDataPaths;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Generador de carga TCP para la Fase III.
 * Permite ejecutar muchas transacciones concurrentes reales contra el
 * servidor, con asientos conflictivos intencionales y reporte detallado.
 */
public final class TcpLoadGenerator {

    private static final String DEFAULT_ZONE = "ALEATORIA";
    private static final int DEFAULT_HOT_SEATS = 5;
    private static final int DEFAULT_CONFLICT_PERCENTAGE = 70;
    private static final int DEFAULT_ARRIVAL_WINDOW_MILLIS = 0;
    private static final int DEFAULT_FOLLOW_UP_DELAY_MILLIS = 350;
    private static final int MAX_FOLLOW_UP_DELAY_MILLIS = 1_100;
    private static final DateTimeFormatter REPORT_TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern(
            "yyyyMMdd-HHmmss", Locale.ROOT
    ).withZone(ZoneId.systemDefault());

    private TcpLoadGenerator() {
    }

    public static void main(String[] args) throws Exception {
        if (containsFlag(args, "--help")) {
            printUsage();
            return;
        }

        LoadGeneratorConfig config = args == null || args.length == 0
                ? promptInteractiveConfig()
                : parseArgs(args);

        execute(config);
    }

    public static LoadGeneratorConfig defaultConfig(String host, int port) {
        return new LoadGeneratorConfig(
                host,
                port,
                100,
                100,
                DEFAULT_ZONE,
                DEFAULT_HOT_SEATS,
                DEFAULT_CONFLICT_PERCENTAGE,
                FollowUpMode.RANDOM,
                DEFAULT_ARRIVAL_WINDOW_MILLIS
        );
    }

    public static LoadTestReport execute(LoadGeneratorConfig config) throws Exception {
        return execute(config, LoadProgressListener.none());
    }

    public static LoadTestReport execute(LoadGeneratorConfig config, LoadProgressListener listener) throws Exception {
        return runLoadTest(config, listener == null ? LoadProgressListener.none() : listener);
    }

    public static String buildConsoleSummary(LoadTestReport report) {
        StringBuilder builder = new StringBuilder();
        builder.append("[LOAD-GENERATOR] Inicio de prueba de carga TCP").append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] host=").append(report.config().host())
                .append(" puerto=").append(report.config().port())
                .append(" zona=").append(report.config().zoneName())
                .append(" transacciones=").append(report.config().totalRequests())
                .append(" workers=").append(report.config().workerThreads())
                .append(" conflicto%=").append(report.config().conflictPercentage())
                .append(" asientosConflictivos=").append(report.hotSeats())
                .append(" modo=").append(report.config().mode().displayName())
                .append(" ventanaLlegadasMs=").append(report.config().arrivalWindowMillis())
                .append(System.lineSeparator())
                .append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] Resumen").append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] transacciones=").append(report.config().totalRequests())
                .append(" solicitudesTcp=").append(report.summary().totalTcpRequests())
                .append(" clientesConcurrentes=").append(report.config().totalRequests())
                .append(" hilos=").append(report.config().workerThreads())
                .append(" zona=").append(report.zoneName())
                .append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] reservasExitosas=").append(report.summary().toggleSuccess())
                .append(" rechazadas=").append(report.summary().rejected())
                .append(" reservadas=").append(report.summary().reserved())
                .append(" canceladas=").append(report.summary().cancelled())
                .append(" compradas=").append(report.summary().purchased())
                .append(" expiradas=").append(report.audit().expirations())
                .append(" errores=").append(report.summary().errors())
                .append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] totalMilisegundos=").append(report.summary().suiteDurationMillis())
                .append(" promedioMilisegundos=")
                .append(String.format(Locale.US, "%.2f", report.summary().avgDurationMillis()))
                .append(" p50=").append(report.summary().p50())
                .append(" p95=").append(report.summary().p95())
                .append(" max=").append(report.summary().max())
                .append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] safety ceroDobleVenta=").append(report.audit().zeroDoubleSales())
                .append(" violacionesDobleVenta=").append(report.audit().doubleSaleViolations())
                .append(" zonasConDerivaSemaforo=").append(report.audit().zonesWithSemaphoreDrift())
                .append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] estadoFinal disponibles=").append(report.audit().finalAvailableSeats())
                .append(" reservados=").append(report.audit().finalReservedSeats())
                .append(" vendidos=").append(report.audit().finalSoldSeats())
                .append(" semaforosCoherentes=").append(report.audit().zeroSemaphoreDrift())
                .append(System.lineSeparator());
        builder.append("[LOAD-GENERATOR] Reporte CSV generado en: ").append(report.reportFile().toAbsolutePath());
        return builder.toString();
    }

    private static LoadTestReport runLoadTest(LoadGeneratorConfig config, LoadProgressListener listener) throws Exception {
        ConcertBookingClient bootstrapClient = new ConcertBookingClient(config.host(), config.port());
        if (!bootstrapClient.isServerReachable()) {
            throw new IllegalStateException("No fue posible alcanzar el servidor TCP en "
                    + config.host() + ":" + config.port() + ".");
        }

        List<ZonePool> zonePools = resolveZonePools(bootstrapClient, config.zoneName(), config.hotSeatCount());
        if (zonePools.isEmpty()) {
            throw new IllegalStateException("No se encontraron zonas disponibles para la prueba de carga.");
        }
        List<String> hotSeats = zonePools.stream()
                .flatMap(zonePool -> zonePool.hotSeats().stream().map(seatId -> zonePool.zoneName() + ":" + seatId))
                .toList();

        validateConcurrencyConfiguration(config);
        ExecutorService pool = Executors.newFixedThreadPool(
                config.workerThreads(),
                namedFactory("load-generator-worker-")
        );
        CountDownLatch readyLatch = new CountDownLatch(config.totalRequests());
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<TransactionRecord>> futures = new ArrayList<>(config.totalRequests());
        AtomicInteger sequence = new AtomicInteger(0);
        AtomicInteger startedCounter = new AtomicInteger(0);
        AtomicInteger completedCounter = new AtomicInteger(0);
        long suiteStartNanos = System.nanoTime();
        Instant suiteStartedAt = Instant.now();

        try {
            listener.onMessage("[LOAD-GENERATOR] Preparando " + config.totalRequests()
                    + " clientes concurrentes con ventana de ingreso de "
                    + (config.arrivalWindowMillis() / 1000.0) + " segundos.");
            for (int index = 0; index < config.totalRequests(); index++) {
                futures.add(pool.submit(createTask(
                        config,
                        zonePools,
                        readyLatch,
                        startLatch,
                        sequence,
                        startedCounter,
                        completedCounter,
                        listener
                )));
            }

            boolean allReady = readyLatch.await(15, TimeUnit.SECONDS);
            if (!allReady) {
                throw new IllegalStateException("No fue posible preparar los workers iniciales del generador a tiempo.");
            }

            listener.onMessage(config.arrivalWindowMillis() == 0
                    ? "[LOAD-GENERATOR] Todos los clientes estan listos. Iniciando salida simultanea real..."
                    : "[LOAD-GENERATOR] Todos los clientes estan listos. Iniciando ingreso gradual...");
            startLatch.countDown();

            List<TransactionRecord> records = new ArrayList<>(config.totalRequests());
            for (Future<TransactionRecord> future : futures) {
                records.add(getTaskResult(future));
            }

            long suiteDurationMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - suiteStartNanos);
            Instant suiteFinishedAt = Instant.now();
            LoadTestSummary summary = buildSummary(config, records, suiteDurationMillis, resolveSummaryZoneName(config, zonePools));
            LoadAudit audit = buildAudit(bootstrapClient, suiteStartedAt, suiteFinishedAt);
            Path reportFile = writeCsvReport(config, records, audit, suiteStartedAt, suiteFinishedAt, suiteDurationMillis);
            LoadTestReport report = new LoadTestReport(
                    config,
                    resolveSummaryZoneName(config, zonePools),
                    new ArrayList<>(hotSeats),
                    records,
                    summary,
                    audit,
                    suiteStartedAt,
                    suiteFinishedAt,
                    reportFile
            );
            System.out.println();
            System.out.println(buildConsoleSummary(report));
            return report;
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private static Callable<TransactionRecord> createTask(LoadGeneratorConfig config,
            List<ZonePool> zonePools,
            CountDownLatch readyLatch,
            CountDownLatch startLatch,
            AtomicInteger sequence,
            AtomicInteger startedCounter,
            AtomicInteger completedCounter,
            LoadProgressListener listener) {
        return () -> {
            int transactionNumber = sequence.incrementAndGet();
            String username = "load-user-" + transactionNumber;
            ZonePool zonePool = chooseZonePool(zonePools);
            String seatId = chooseSeat(config, zonePool);
            boolean hotSeat = zonePool.hotSeats().contains(seatId);
            FollowUpMode effectiveMode = chooseEffectiveMode(config.mode());
            ConcertBookingClient client = new ConcertBookingClient(config.host(), config.port());
            readyLatch.countDown();
            startLatch.await(15, TimeUnit.SECONDS);
            waitForScheduledArrival(config, transactionNumber);

            int started = startedCounter.incrementAndGet();
            listener.onMessage("[LOAD-GENERATOR] Usuario " + started + "/" + config.totalRequests()
                    + " entra: " + username
                    + " intenta " + zonePool.zoneName() + "-" + seatId
                    + " en modo " + effectiveMode.displayName() + ".");

            Instant startedAt = Instant.now();
            long startedNanos = System.nanoTime();
            int tcpRequestsExecuted = 0;
            String reservationId = null;
            String finalStatus = "FALLIDA";
            String detailMessage;
            boolean toggleSuccessful = false;
            boolean followUpSuccessful = false;
            String followUpAction = "NINGUNA";

            try {
                tcpRequestsExecuted++;
                ReservationResult toggleResult = client.toggleSeat(username, zonePool.zoneName(), seatId);
                toggleSuccessful = toggleResult.successful();
                detailMessage = sanitize(toggleResult.message());
                Reservation reservation = toggleResult.reservation();
                reservationId = reservation == null ? null : reservation.getReservationId();

                if (!toggleSuccessful || reservationId == null || effectiveMode == FollowUpMode.TOGGLE_ONLY) {
                    finalStatus = toggleSuccessful ? "RESERVADA" : "RECHAZADA";
                } else {
                    sleepSilently(ThreadLocalRandom.current().nextInt(
                            DEFAULT_FOLLOW_UP_DELAY_MILLIS,
                            MAX_FOLLOW_UP_DELAY_MILLIS + 1
                    ));

                    ReservationResult followUpResult;
                    if (effectiveMode == FollowUpMode.TOGGLE_AND_CANCEL) {
                        followUpAction = "CANCELAR";
                        tcpRequestsExecuted++;
                        followUpResult = client.cancelReservation(reservationId, username);
                        finalStatus = followUpResult.successful() ? "CANCELADA" : "RESERVADA";
                    } else {
                        followUpAction = "COMPRAR";
                        tcpRequestsExecuted++;
                        followUpResult = client.confirmPurchase(reservationId, username);
                        finalStatus = followUpResult.successful() ? "COMPRADA" : "RESERVADA";
                    }

                    followUpSuccessful = followUpResult.successful();
                    detailMessage = sanitize(detailMessage + " | " + followUpAction + ": " + followUpResult.message());
                }
            } catch (Exception ex) {
                detailMessage = sanitize("Excepcion durante la transaccion: " + ex.getMessage());
                finalStatus = "ERROR";
            }

            long durationMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
            Instant finishedAt = Instant.now();
            int completed = completedCounter.incrementAndGet();
            listener.onMessage("[LOAD-GENERATOR] Resultado " + completed + "/" + config.totalRequests()
                    + ": " + username
                    + " -> " + zonePool.zoneName() + "-" + seatId
                    + " => " + finalStatus
                    + " (" + durationMillis + " ms)");

            return new TransactionRecord(
                    transactionNumber,
                    username,
                    zonePool.zoneName(),
                    seatId,
                    hotSeat,
                    effectiveMode.displayName(),
                    startedAt.toString(),
                    finishedAt.toString(),
                    durationMillis,
                    tcpRequestsExecuted,
                    toggleSuccessful,
                    followUpAction,
                    followUpSuccessful,
                    reservationId,
                    finalStatus,
                    detailMessage
            );
        };
    }

    private static TransactionRecord getTaskResult(Future<TransactionRecord> future) throws Exception {
        try {
            return future.get(60, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new IllegalStateException("Una tarea del generador de carga fallo: " + cause.getMessage(), cause);
        }
    }

    private static LoadTestSummary buildSummary(LoadGeneratorConfig config,
            List<TransactionRecord> records,
            long suiteDurationMillis,
            String zoneName) {
        long toggleSuccess = records.stream().filter(TransactionRecord::toggleSuccessful).count();
        long rejected = records.stream().filter(record -> "RECHAZADA".equals(record.finalStatus())).count();
        long purchased = records.stream().filter(record -> "COMPRADA".equals(record.finalStatus())).count();
        long cancelled = records.stream().filter(record -> "CANCELADA".equals(record.finalStatus())).count();
        long reserved = records.stream().filter(record -> "RESERVADA".equals(record.finalStatus())).count();
        long errors = records.stream().filter(record -> "ERROR".equals(record.finalStatus())).count();
        long totalTcpRequests = records.stream().mapToLong(TransactionRecord::tcpRequestsExecuted).sum();
        double avgDuration = records.stream()
                .mapToLong(TransactionRecord::durationMillis)
                .average()
                .orElse(0.0);

        List<Long> durations = records.stream()
                .map(TransactionRecord::durationMillis)
                .sorted()
                .toList();
        return new LoadTestSummary(
                zoneName,
                toggleSuccess,
                rejected,
                reserved,
                cancelled,
                purchased,
                errors,
                totalTcpRequests,
                suiteDurationMillis,
                avgDuration,
                percentile(durations, 0.50),
                percentile(durations, 0.95),
                durations.isEmpty() ? 0 : durations.get(durations.size() - 1)
        );
    }

    private static LoadAudit buildAudit(ConcertBookingClient client,
            Instant suiteStartedAt,
            Instant suiteFinishedAt) {
        List<LogEntry> logs = client.getLogs().stream()
                .filter(entry -> entry.getClient().startsWith("load-user-"))
                .filter(entry -> isWithinWindow(entry.getTimestamp(), suiteStartedAt, suiteFinishedAt))
                .toList();

        Map<String, Integer> purchasedSeats = new LinkedHashMap<>();
        long expirations = 0L;
        for (LogEntry entry : logs) {
            if ("RESERVATION_RELEASE".equals(entry.getOperation()) && "EXPIRED".equals(entry.getResult())) {
                expirations++;
            }

            if ("CONFIRM_PURCHASE".equals(entry.getOperation()) && "PURCHASED".equals(entry.getResult())) {
                String seatKey = entry.getZone() + ":" + entry.getSeatId();
                purchasedSeats.merge(seatKey, 1, Integer::sum);
            }
        }

        long doubleSaleViolations = purchasedSeats.values().stream()
                .filter(count -> count > 1)
                .count();

        List<ZoneAudit> zones = client.getZones().stream()
                .map(zone -> new ZoneAudit(
                zone.getName(),
                zone.getTotalSeats(),
                zone.getAvailableSeats(),
                zone.getReservedSeats(),
                zone.getSoldSeats(),
                zone.getSemaphoreAvailablePermits(),
                zone.isAvailabilitySemaphoreConsistent()
        ))
                .sorted(Comparator.comparing(ZoneAudit::zoneName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        long zonesWithSemaphoreDrift = zones.stream()
                .filter(zone -> !zone.semaphoreConsistent())
                .count();
        long finalAvailableSeats = zones.stream().mapToLong(ZoneAudit::availableSeats).sum();
        long finalReservedSeats = zones.stream().mapToLong(ZoneAudit::reservedSeats).sum();
        long finalSoldSeats = zones.stream().mapToLong(ZoneAudit::soldSeats).sum();

        return new LoadAudit(
                expirations,
                doubleSaleViolations,
                zonesWithSemaphoreDrift,
                finalAvailableSeats,
                finalReservedSeats,
                finalSoldSeats,
                zones,
                doubleSaleViolations == 0L,
                zonesWithSemaphoreDrift == 0L
        );
    }

    private static void validateConcurrencyConfiguration(LoadGeneratorConfig config) {
        if (config.workerThreads() < config.totalRequests()) {
            throw new IllegalArgumentException("Para una prueba concurrente real, la cantidad de hilos debe ser "
                    + "mayor o igual a la cantidad de transacciones. Valor actual: hilos="
                    + config.workerThreads() + ", transacciones=" + config.totalRequests() + ".");
        }
    }

    private static ThreadFactory namedFactory(String prefix) {
        AtomicInteger sequence = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + sequence.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    private static Path writeCsvReport(LoadGeneratorConfig config,
            List<TransactionRecord> records,
            LoadAudit audit,
            Instant suiteStartedAt,
            Instant suiteFinishedAt,
            long suiteDurationMillis) throws IOException {
        Path reportDirectory = AppDataPaths.dataDirectory().resolve("reports");
        Files.createDirectories(reportDirectory);

        String fileName = "tcp-load-report-" + REPORT_TIMESTAMP_FORMAT.format(suiteStartedAt) + ".csv";
        Path reportFile = reportDirectory.resolve(fileName);
        List<String> lines = new ArrayList<>();
        lines.add("suite_started_at,suite_finished_at,host,port,zone,total_transactions,worker_threads,conflict_percentage,hot_seat_count,mode,arrival_window_millis,total_suite_millis");
        lines.add(csvRow(
                suiteStartedAt.toString(),
                suiteFinishedAt.toString(),
                config.host(),
                String.valueOf(config.port()),
                config.zoneName(),
                String.valueOf(config.totalRequests()),
                String.valueOf(config.workerThreads()),
                String.valueOf(config.conflictPercentage()),
                String.valueOf(config.hotSeatCount()),
                config.mode().displayName(),
                String.valueOf(config.arrivalWindowMillis()),
                String.valueOf(suiteDurationMillis)
        ));
        lines.add("");
        lines.add("transaction_number,username,zone,seat_id,hot_seat,mode,started_at,finished_at,duration_millis,tcp_requests_executed,toggle_successful,follow_up_action,follow_up_successful,reservation_id,final_status,detail_message");

        records.stream()
                .sorted(Comparator.comparingInt(TransactionRecord::transactionNumber))
                .forEach(record -> lines.add(csvRow(
                String.valueOf(record.transactionNumber()),
                record.username(),
                record.zoneName(),
                record.seatId(),
                String.valueOf(record.hotSeat()),
                record.mode(),
                record.startedAt(),
                record.finishedAt(),
                String.valueOf(record.durationMillis()),
                String.valueOf(record.tcpRequestsExecuted()),
                String.valueOf(record.toggleSuccessful()),
                record.followUpAction(),
                String.valueOf(record.followUpSuccessful()),
                nullable(record.reservationId()),
                record.finalStatus(),
                record.detailMessage()
        )));

        lines.add("");
        lines.add("audit_metric,value");
        lines.add(csvRow("expirations", String.valueOf(audit.expirations())));
        lines.add(csvRow("double_sale_violations", String.valueOf(audit.doubleSaleViolations())));
        lines.add(csvRow("zones_with_semaphore_drift", String.valueOf(audit.zonesWithSemaphoreDrift())));
        lines.add(csvRow("final_available_seats", String.valueOf(audit.finalAvailableSeats())));
        lines.add(csvRow("final_reserved_seats", String.valueOf(audit.finalReservedSeats())));
        lines.add(csvRow("final_sold_seats", String.valueOf(audit.finalSoldSeats())));
        lines.add(csvRow("zero_double_sales", String.valueOf(audit.zeroDoubleSales())));
        lines.add(csvRow("zero_semaphore_drift", String.valueOf(audit.zeroSemaphoreDrift())));
        lines.add("");
        lines.add("zone_name,total_seats,available_seats,reserved_seats,sold_seats,semaphore_permits,semaphore_consistent");
        audit.zones().forEach(zone -> lines.add(csvRow(
                zone.zoneName(),
                String.valueOf(zone.totalSeats()),
                String.valueOf(zone.availableSeats()),
                String.valueOf(zone.reservedSeats()),
                String.valueOf(zone.soldSeats()),
                String.valueOf(zone.semaphorePermits()),
                String.valueOf(zone.semaphoreConsistent())
        )));

        Files.write(reportFile, lines, StandardCharsets.UTF_8);
        return reportFile;
    }

    private static LoadGeneratorConfig promptInteractiveConfig() throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String host = askString(reader,
                "Host del servidor [" + TcpConnectionSettings.resolveClientHost() + "]: ",
                TcpConnectionSettings.resolveClientHost());
        int port = askInt(reader,
                "Puerto del servidor [" + TcpConnectionSettings.resolvePort() + "]: ",
                TcpConnectionSettings.resolvePort(),
                1);
        int totalRequests = askInt(reader, "Cantidad de transacciones concurrentes (ej. 100, 200, 500): ", 100, 1);
        int workers = askInt(reader,
                "Cantidad de hilos workers [" + recommendedWorkers(totalRequests) + "]: ",
                recommendedWorkers(totalRequests),
                1);
        String zoneName = askString(reader, "Zona objetivo [" + DEFAULT_ZONE + "]: ", DEFAULT_ZONE);
        int hotSeatCount = askInt(reader,
                "Cantidad de asientos conflictivos [" + DEFAULT_HOT_SEATS + "]: ",
                DEFAULT_HOT_SEATS,
                1);
        int conflictPercentage = askInt(reader,
                "Porcentaje de solicitudes conflictivas 0-100 [" + DEFAULT_CONFLICT_PERCENTAGE + "]: ",
                DEFAULT_CONFLICT_PERCENTAGE,
                0,
                100);
        FollowUpMode mode = askMode(reader);
        int arrivalWindowMillis = askInt(reader,
                "Ventana de ingreso en ms [0 para simultaneo real, 30000 para demostracion visible] ["
                + DEFAULT_ARRIVAL_WINDOW_MILLIS + "]: ",
                DEFAULT_ARRIVAL_WINDOW_MILLIS,
                0);

        return new LoadGeneratorConfig(
                host,
                port,
                totalRequests,
                workers,
                zoneName,
                hotSeatCount,
                conflictPercentage,
                mode,
                arrivalWindowMillis
        );
    }

    private static LoadGeneratorConfig parseArgs(String[] args) {
        String host = TcpConnectionSettings.resolveClientHost();
        int port = TcpConnectionSettings.resolvePort();
        Integer totalRequests = null;
        Integer workerThreads = null;
        String zoneName = DEFAULT_ZONE;
        int hotSeatCount = DEFAULT_HOT_SEATS;
        int conflictPercentage = DEFAULT_CONFLICT_PERCENTAGE;
        FollowUpMode mode = FollowUpMode.TOGGLE_AND_CANCEL;
        int arrivalWindowMillis = DEFAULT_ARRIVAL_WINDOW_MILLIS;

        for (int index = 0; index < args.length; index++) {
            String arg = args[index];
            switch (arg) {
                case "--host":
                    host = requireValue(args, ++index, arg);
                    break;
                case "--port":
                    port = parsePositiveInt(requireValue(args, ++index, arg), "port");
                    break;
                case "--requests":
                    totalRequests = parsePositiveInt(requireValue(args, ++index, arg), "requests");
                    break;
                case "--workers":
                    workerThreads = parsePositiveInt(requireValue(args, ++index, arg), "workers");
                    break;
                case "--zone":
                    zoneName = requireValue(args, ++index, arg);
                    break;
                case "--hot-seats":
                    hotSeatCount = parsePositiveInt(requireValue(args, ++index, arg), "hot-seats");
                    break;
                case "--conflict-percentage":
                    conflictPercentage = parseRangeInt(requireValue(args, ++index, arg), "conflict-percentage", 0, 100);
                    break;
                case "--mode":
                    mode = FollowUpMode.fromInput(requireValue(args, ++index, arg));
                    break;
                case "--arrival-window-millis":
                    arrivalWindowMillis = parseRangeInt(requireValue(args, ++index, arg),
                            "arrival-window-millis", 0, Integer.MAX_VALUE);
                    break;
                default:
                    throw new IllegalArgumentException("Argumento no reconocido: " + arg);
            }
        }

        if (totalRequests == null) {
            throw new IllegalArgumentException("Debe indicar --requests cuando use argumentos.");
        }

        return new LoadGeneratorConfig(
                host,
                port,
                totalRequests,
                workerThreads == null ? recommendedWorkers(totalRequests) : workerThreads,
                zoneName,
                hotSeatCount,
                conflictPercentage,
                mode,
                arrivalWindowMillis
        );
    }

    private static String requireValue(String[] args, int index, String flag) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Falta el valor para " + flag + ".");
        }
        return args[index];
    }

    private static int askInt(BufferedReader reader, String prompt, int defaultValue, int minValue) throws IOException {
        while (true) {
            System.out.print(prompt);
            String line = reader.readLine();
            if (line == null || line.isBlank()) {
                return defaultValue;
            }

            try {
                int value = Integer.parseInt(line.trim());
                if (value < minValue) {
                    System.out.println("Debe ingresar un valor mayor o igual a " + minValue + ".");
                    continue;
                }
                return value;
            } catch (NumberFormatException ex) {
                System.out.println("Valor invalido. Ingrese un numero entero.");
            }
        }
    }

    private static int askInt(BufferedReader reader, String prompt,
            int defaultValue, int minValue, int maxValue) throws IOException {
        while (true) {
            int value = askInt(reader, prompt, defaultValue, minValue);
            if (value > maxValue) {
                System.out.println("Debe ingresar un valor entre " + minValue + " y " + maxValue + ".");
                continue;
            }
            return value;
        }
    }

    private static String askString(BufferedReader reader, String prompt, String defaultValue) throws IOException {
        System.out.print(prompt);
        String line = reader.readLine();
        if (line == null || line.isBlank()) {
            return defaultValue;
        }
        return line.trim();
    }

    private static FollowUpMode askMode(BufferedReader reader) throws IOException {
        while (true) {
            System.out.print("Modo [1=solo_reservar, 2=reservar_y_cancelar, 3=reservar_y_comprar] [2]: ");
            String line = reader.readLine();
            if (line == null || line.isBlank() || "2".equals(line.trim())) {
                return FollowUpMode.TOGGLE_AND_CANCEL;
            }
            if ("1".equals(line.trim())) {
                return FollowUpMode.TOGGLE_ONLY;
            }
            if ("3".equals(line.trim())) {
                return FollowUpMode.TOGGLE_AND_PURCHASE;
            }

            try {
                return FollowUpMode.fromInput(line.trim());
            } catch (IllegalArgumentException ex) {
                System.out.println(ex.getMessage());
            }
        }
    }

    private static int parsePositiveInt(String value, String fieldName) {
        return parseRangeInt(value, fieldName, 1, Integer.MAX_VALUE);
    }

    private static int parseRangeInt(String value, String fieldName, int minValue, int maxValue) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < minValue || parsed > maxValue) {
                throw new IllegalArgumentException("El valor de " + fieldName
                        + " debe estar entre " + minValue + " y " + maxValue + ".");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("El valor de " + fieldName + " debe ser numerico.", ex);
        }
    }

    private static List<String> extractSeatIds(Zone zone) {
        List<String> seatIds = new ArrayList<>();
        Seat[][] matrix = zone.getSeatMatrix();
        if (matrix == null) {
            return seatIds;
        }

        for (Seat[] row : matrix) {
            if (row == null) {
                continue;
            }
            for (Seat seat : row) {
                if (seat != null) {
                    seatIds.add(seat.getSeatId());
                }
            }
        }
        return seatIds;
    }

    private static List<ZonePool> resolveZonePools(ConcertBookingClient client, String requestedZone, int hotSeatCount) {
        List<Zone> zones = client.getZones();
        List<ZonePool> pools = new ArrayList<>();

        for (Zone zone : zones) {
            if (!DEFAULT_ZONE.equalsIgnoreCase(requestedZone)
                    && !zone.getName().equalsIgnoreCase(requestedZone)) {
                continue;
            }

            List<String> seatIds = extractSeatIds(zone);
            if (seatIds.isEmpty()) {
                continue;
            }

            List<String> hotSeats = new ArrayList<>(seatIds.subList(0, Math.min(hotSeatCount, seatIds.size())));
            pools.add(new ZonePool(zone.getName(), seatIds, hotSeats));
        }
        return pools;
    }

    private static String resolveSummaryZoneName(LoadGeneratorConfig config, List<ZonePool> zonePools) {
        return DEFAULT_ZONE.equalsIgnoreCase(config.zoneName())
                ? "ALEATORIA (" + zonePools.size() + " zonas)"
                : config.zoneName();
    }

    private static ZonePool chooseZonePool(List<ZonePool> zonePools) {
        return zonePools.get(ThreadLocalRandom.current().nextInt(zonePools.size()));
    }

    private static String chooseSeat(LoadGeneratorConfig config, ZonePool zonePool) {
        Random random = ThreadLocalRandom.current();
        boolean conflictPick = !zonePool.hotSeats().isEmpty() && random.nextInt(100) < config.conflictPercentage();
        List<String> source = conflictPick ? zonePool.hotSeats() : zonePool.allSeatIds();
        return source.get(random.nextInt(source.size()));
    }

    private static FollowUpMode chooseEffectiveMode(FollowUpMode mode) {
        if (mode != FollowUpMode.RANDOM) {
            return mode;
        }

        int value = ThreadLocalRandom.current().nextInt(3);
        return switch (value) {
            case 0 -> FollowUpMode.TOGGLE_ONLY;
            case 1 -> FollowUpMode.TOGGLE_AND_CANCEL;
            default -> FollowUpMode.TOGGLE_AND_PURCHASE;
        };
    }

    private static int recommendedWorkers(int totalRequests) {
        return Math.max(1, totalRequests);
    }

    private static void waitForScheduledArrival(LoadGeneratorConfig config, int transactionNumber) {
        long arrivalWindowMillis = Math.max(0L, config.arrivalWindowMillis());
        if (arrivalWindowMillis <= 0L || config.totalRequests() <= 1) {
            return;
        }

        long offsetMillis = Math.round(((double) (transactionNumber - 1) * arrivalWindowMillis)
                / (double) (config.totalRequests() - 1));
        sleepSilently(offsetMillis);
    }

    private static long percentile(List<Long> sortedDurations, double percentile) {
        if (sortedDurations == null || sortedDurations.isEmpty()) {
            return 0L;
        }

        int index = (int) Math.ceil(percentile * sortedDurations.size()) - 1;
        index = Math.max(0, Math.min(index, sortedDurations.size() - 1));
        return sortedDurations.get(index);
    }

    private static boolean isWithinWindow(String timestamp, Instant suiteStartedAt, Instant suiteFinishedAt) {
        if (timestamp == null || timestamp.isBlank()) {
            return false;
        }

        try {
            Instant instant = Instant.parse(timestamp);
            return !instant.isBefore(suiteStartedAt.minusSeconds(1))
                    && !instant.isAfter(suiteFinishedAt.plusSeconds(5));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static void sleepSilently(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean containsFlag(String[] args, String flag) {
        if (args == null) {
            return false;
        }

        for (String arg : args) {
            if (flag.equalsIgnoreCase(arg)) {
                return true;
            }
        }
        return false;
    }

    private static String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.replace("\r", " ").replace("\n", " ").trim();
    }

    private static String nullable(String value) {
        return value == null ? "-" : value;
    }

    private static String csvRow(String... columns) {
        List<String> escaped = new ArrayList<>(columns.length);
        for (String column : columns) {
            String safeValue = column == null ? "" : column;
            escaped.add("\"" + safeValue.replace("\"", "\"\"") + "\"");
        }
        return String.join(",", escaped);
    }

    private static void printUsage() {
        System.out.println("Uso interactivo:");
        System.out.println("  java ... cr.ac.una.concurrentconcertbookingsystem.simulation.TcpLoadGenerator");
        System.out.println();
        System.out.println("Uso por argumentos:");
        System.out.println("  java ... TcpLoadGenerator --requests 500 [--workers 32] [--zone General]");
        System.out.println("       [--host 192.168.1.50] [--port 5050] [--hot-seats 5]");
        System.out.println("       [--conflict-percentage 70] [--mode toggle_and_cancel]");
        System.out.println("       [--arrival-window-millis 0]");
        System.out.println();
        System.out.println("Notas:");
        System.out.println("  Use --arrival-window-millis 0 para una salida realmente simultanea.");
        System.out.println("  Para defensa formal, configure hilos >= transacciones.");
        System.out.println();
        System.out.println("Modos:");
        System.out.println("  toggle_only         Hace solo el intento de reservar el asiento.");
        System.out.println("  toggle_and_cancel   Reserva y luego cancela. Recomendado para carga sostenida.");
        System.out.println("  toggle_and_purchase Reserva y luego confirma compra.");
    }

    public record LoadGeneratorConfig(
            String host,
            int port,
            int totalRequests,
            int workerThreads,
            String zoneName,
            int hotSeatCount,
            int conflictPercentage,
            FollowUpMode mode,
            int arrivalWindowMillis) {
    }

    public record TransactionRecord(
            int transactionNumber,
            String username,
            String zoneName,
            String seatId,
            boolean hotSeat,
            String mode,
            String startedAt,
            String finishedAt,
            long durationMillis,
            int tcpRequestsExecuted,
            boolean toggleSuccessful,
            String followUpAction,
            boolean followUpSuccessful,
            String reservationId,
            String finalStatus,
            String detailMessage) {
    }

    public record LoadTestSummary(
            String zoneName,
            long toggleSuccess,
            long rejected,
            long reserved,
            long cancelled,
            long purchased,
            long errors,
            long totalTcpRequests,
            long suiteDurationMillis,
            double avgDurationMillis,
            long p50,
            long p95,
            long max) {
    }

    public record LoadTestReport(
            LoadGeneratorConfig config,
            String zoneName,
            List<String> hotSeats,
            List<TransactionRecord> records,
            LoadTestSummary summary,
            LoadAudit audit,
            Instant startedAt,
            Instant finishedAt,
            Path reportFile) {
    }

    public record LoadAudit(
            long expirations,
            long doubleSaleViolations,
            long zonesWithSemaphoreDrift,
            long finalAvailableSeats,
            long finalReservedSeats,
            long finalSoldSeats,
            List<ZoneAudit> zones,
            boolean zeroDoubleSales,
            boolean zeroSemaphoreDrift) {
    }

    public record ZoneAudit(
            String zoneName,
            int totalSeats,
            int availableSeats,
            int reservedSeats,
            int soldSeats,
            int semaphorePermits,
            boolean semaphoreConsistent) {
    }

    private record ZonePool(String zoneName, List<String> allSeatIds, List<String> hotSeats) {
    }

    @FunctionalInterface
    public interface LoadProgressListener {

        void onMessage(String message);

        static LoadProgressListener none() {
            return message -> {
            };
        }
    }

    public enum FollowUpMode {
        RANDOM,
        TOGGLE_ONLY,
        TOGGLE_AND_CANCEL,
        TOGGLE_AND_PURCHASE;

        public String displayName() {
            return switch (this) {
                case RANDOM -> "ALEATORIO";
                case TOGGLE_ONLY -> "SOLO_RESERVAR";
                case TOGGLE_AND_CANCEL -> "RESERVAR_Y_CANCELAR";
                case TOGGLE_AND_PURCHASE -> "RESERVAR_Y_COMPRAR";
            };
        }

        public static FollowUpMode fromInput(String input) {
            String normalized = Optional.ofNullable(input)
                    .orElse("")
                    .trim()
                    .replace('-', '_')
                    .replace(' ', '_')
                    .toUpperCase(Locale.ROOT);

            for (FollowUpMode mode : values()) {
                if (mode.name().equals(normalized)) {
                    return mode;
                }
            }

            if ("SOLO_RESERVAR".equals(normalized)) {
                return TOGGLE_ONLY;
            }
            if ("ALEATORIO".equals(normalized)) {
                return RANDOM;
            }
            if ("RESERVAR_Y_CANCELAR".equals(normalized)) {
                return TOGGLE_AND_CANCEL;
            }
            if ("RESERVAR_Y_COMPRAR".equals(normalized)) {
                return TOGGLE_AND_PURCHASE;
            }

            throw new IllegalArgumentException("Modo invalido: " + input
                    + ". Use random, toggle_only, toggle_and_cancel, toggle_and_purchase,"
                    + " aleatorio, solo_reservar, reservar_y_cancelar o reservar_y_comprar.");
        }
    }
}
