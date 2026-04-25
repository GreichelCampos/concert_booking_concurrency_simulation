package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import cr.ac.una.concurrentconcertbookingsystem.network.TcpConnectionSettings;

/**
 * Prueba rapida para confirmar que el servidor TCP responde consultas basicas.
 */
public final class TcpSmokeSimulation {

    private TcpSmokeSimulation() {
    }

    public static void main(String[] args) {
        ConcertBookingServer server = new ConcertBookingServer(
                cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager.getInstance(),
                cr.ac.una.concurrentconcertbookingsystem.service.UserManager.getInstance(),
                cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog.getInstance(),
                TcpConnectionSettings.DEFAULT_SERVER_BIND_HOST,
                TcpConnectionSettings.DEFAULT_PORT
        );
        server.start();

        try {
            ConcertBookingClient client = new ConcertBookingClient(
                    TcpConnectionSettings.DEFAULT_CLIENT_HOST,
                    TcpConnectionSettings.DEFAULT_PORT
            );
            System.out.println("zones=" + client.getZones().size());
            System.out.println("logs=" + client.getLogs().size());
            System.out.println("tcp_smoke=OK");
        } finally {
            server.stop();
        }
    }
}
