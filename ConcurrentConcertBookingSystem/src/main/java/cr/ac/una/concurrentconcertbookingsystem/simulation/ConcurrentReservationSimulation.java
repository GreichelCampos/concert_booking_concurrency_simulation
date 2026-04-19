package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class ConcurrentReservationSimulation {

    private static final long DEMO_TTL_MILLIS = TimeUnit.SECONDS.toMillis(8);

    public static void main(String[] args) throws InterruptedException {
        ConcurrentLog demoLog = ConcurrentLog.inMemory();
        ReservationManager manager = new ReservationManager(
                List.of(Zone.create("VIP", 3, 4)),
                List.of(),
                demoLog,
                DEMO_TTL_MILLIS
        );

        ExecutorService clientPool = Executors.newFixedThreadPool(4, namedFactory("demo-client-"));

        try {
            clientPool.submit(() -> printResult(
                    "Ana",
                    manager.reserveSeats("Ana", "VIP", List.of("A1", "A2"), DEMO_TTL_MILLIS)
            ));

            clientPool.submit(() -> printResult(
                    "Luis",
                    manager.reserveSeats("Luis", "VIP", List.of("A1"), DEMO_TTL_MILLIS)
            ));

            clientPool.submit(() -> {
                ReservationResult result = manager.reserveSeats("Marta", "VIP", List.of("B1", "B2"), DEMO_TTL_MILLIS);
                printResult("Marta", result);

                if (result.successful() && result.reservation() != null) {
                    sleepSilently(1500);
                    printResult(
                            "Marta-compra",
                            manager.confirmPurchase(result.reservation().getReservationId(), "Marta")
                    );
                }
            });

            clientPool.shutdown();
            clientPool.awaitTermination(15, TimeUnit.SECONDS);

            System.out.println();
            System.out.println("Esperando expiracion automatica de la reserva de Ana...");
            sleepSilently(DEMO_TTL_MILLIS + 1000);

            printResult("Pedro", manager.reserveSeats("Pedro", "VIP", List.of("A1"), DEMO_TTL_MILLIS));

            Zone finalZone = manager.getZoneSnapshot("VIP").orElseThrow();
            System.out.println();
            System.out.println("Estado final de la zona VIP:");
            System.out.println("Disponibles: " + finalZone.getAvailableSeats());
            System.out.println("Reservados: " + finalZone.getReservedSeats());
            System.out.println("Vendidos: " + finalZone.getSoldSeats());

            System.out.println();
            System.out.println("Bitacora concurrente:");
            demoLog.getEntriesNewestFirst().forEach(entry
                    -> System.out.println(entry.getDate() + " " + entry.getTime() + " | " + entry.getAction()));
        } finally {
            manager.close();
            if (!clientPool.isShutdown()) {
                clientPool.shutdownNow();
            }
        }
    }

    private static void printResult(String actor, ReservationResult result) {
        String reservationId = result.reservation() == null ? "-" : result.reservation().getReservationId();
        System.out.println("[" + Thread.currentThread().getName() + "] "
                + actor + " -> " + result.message() + " | reserva=" + reservationId);
    }

    private static ThreadFactory namedFactory(String prefix) {
        AtomicInteger sequence = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + sequence.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        };
    }

    private static void sleepSilently(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
