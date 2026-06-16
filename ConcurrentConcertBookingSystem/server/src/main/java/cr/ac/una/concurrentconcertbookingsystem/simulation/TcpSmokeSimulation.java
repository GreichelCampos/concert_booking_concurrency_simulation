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
        SmokeConfig config = SmokeConfig.fromArgs(args);
        ConcertBookingServer server = null;

        if (config.startEmbeddedServer()) {
            server = new ConcertBookingServer(
                    cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager.getInstance(),
                    cr.ac.una.concurrentconcertbookingsystem.service.UserManager.getInstance(),
                    cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog.getInstance(),
                    TcpConnectionSettings.DEFAULT_SERVER_BIND_HOST,
                    config.port()
            );
            server.start();
        }

        try {
            ConcertBookingClient client = new ConcertBookingClient(
                    config.host(),
                    config.port()
            );
            System.out.println("zones=" + client.getZones().size());
            System.out.println("logs=" + client.getLogs().size());
            System.out.println("host=" + config.host());
            System.out.println("port=" + config.port());
            System.out.println("embeddedServer=" + config.startEmbeddedServer());
            System.out.println("tcp_smoke=OK");
        } finally {
            if (server != null) {
                server.stop();
            }
        }
    }

    private record SmokeConfig(String host, int port, boolean startEmbeddedServer) {

        private static SmokeConfig fromArgs(String[] args) {
            String host = TcpConnectionSettings.resolveClientHost();
            int port = TcpConnectionSettings.resolvePort();
            boolean startEmbeddedServer = true;

            if (args == null) {
                return new SmokeConfig(host, port, true);
            }

            for (int index = 0; index < args.length; index++) {
                String arg = args[index];
                switch (arg) {
                    case "--host":
                        host = requireValue(args, ++index, arg);
                        break;
                    case "--port":
                        port = Integer.parseInt(requireValue(args, ++index, arg));
                        break;
                    case "--external-server":
                        startEmbeddedServer = false;
                        break;
                    default:
                        throw new IllegalArgumentException("Argumento no reconocido: " + arg);
                }
            }

            return new SmokeConfig(host, port, startEmbeddedServer);
        }

        private static String requireValue(String[] args, int index, String flag) {
            if (index >= args.length) {
                throw new IllegalArgumentException("Falta el valor para " + flag + ".");
            }
            return args[index];
        }
    }
}
