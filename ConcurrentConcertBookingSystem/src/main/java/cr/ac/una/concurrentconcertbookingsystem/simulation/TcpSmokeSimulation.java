package cr.ac.una.concurrentconcertbookingsystem.simulation;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;

/**
 * Prueba rapida para confirmar que el servidor TCP responde consultas basicas.
 */
public final class TcpSmokeSimulation {

    private TcpSmokeSimulation() {
    }

    public static void main(String[] args) {
        ConcertBookingServer server = ConcertBookingServer.getInstance();
        server.start();

        try {
            ConcertBookingClient client = ConcertBookingClient.getInstance();
            System.out.println("zones=" + client.getZones().size());
            System.out.println("logs=" + client.getLogs().size());
            System.out.println("tcp_smoke=OK");
        } finally {
            server.stop();
        }
    }
}
