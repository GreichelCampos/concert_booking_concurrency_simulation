package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class ConcurrentReservationSimulation {

    private static final long DEMO_TTL_MILLIS = 1_500L;

    private ConcurrentReservationSimulation() {
    }

    public static void main(String[] args) throws InterruptedException {
        ConcurrentLog log = ConcurrentLog.inMemory();
        ReservationManager manager = new ReservationManager(
                List.of(Zone.create("VIP", 3, 4)),
                List.of(),
                log,
                DEMO_TTL_MILLIS
        );

        ExecutorService executor = Executors.newFixedThreadPool(4);
        executor.submit(simulatedClient(manager, "cliente-1", List.of("A1", "A2"), true, 400L));
        executor.submit(simulatedClient(manager, "cliente-2", List.of("A1"), true, 0L));
        executor.submit(simulatedClient(manager, "cliente-3", List.of("A3"), false, 0L));
        executor.submit(simulatedClient(manager, "cliente-4", List.of("B1", "B2"), true, 2_200L));

        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
        Thread.sleep(DEMO_TTL_MILLIS + 500L);
        manager.releaseExpiredReservations();

        Zone vip = manager.getZoneSnapshot("VIP").orElseThrow();
        System.out.println("Resumen final de VIP:");
        System.out.println("Disponibles = " + vip.getAvailableSeats());
        System.out.println("Reservados  = " + vip.getReservedSeats());
        System.out.println("Vendidos    = " + vip.getSoldSeats());
        System.out.println();
        System.out.println("Bitacora:");
        for (LogEntry entry : log.getEntries()) {
            System.out.println("[" + entry.getDate() + " " + entry.getTime() + "] " + entry.getAction());
        }

        manager.close();
    }

    private static Runnable simulatedClient(ReservationManager manager, String username,
            List<String> seats, boolean confirmPurchase, long waitBeforePurchaseMillis) {
        return () -> {
            Thread.currentThread().setName(username);

            ReservationResult reserveResult = manager.reserveSeats(username, "VIP", seats, DEMO_TTL_MILLIS);
            System.out.println(username + " -> reservar " + seats + ": " + reserveResult.message());

            if (!reserveResult.successful() || reserveResult.reservation() == null) {
                return;
            }

            if (!confirmPurchase) {
                return;
            }

            sleepQuietly(waitBeforePurchaseMillis);
            ReservationResult purchaseResult = manager.confirmPurchase(
                    reserveResult.reservation().getReservationId(),
                    username
            );
            System.out.println(username + " -> comprar " + seats + ": " + purchaseResult.message());
        };
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
