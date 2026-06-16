package cr.ac.una.concurrentconcertbookingsystem.network;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.User;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.model.ZoneSummary;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.util.Respuesta;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Cliente TCP usado por las pantallas JavaFX y las simulaciones.
 * Mantiene la interfaz sencilla para que los controladores no construyan
 * sockets ni interpreten respuestas manualmente.
 */
public class ConcertBookingClient {

    private static final int CONNECT_TIMEOUT_MILLIS = 2_000;
    private static final int READ_TIMEOUT_MILLIS = 5_000;
    private static final int EXIT_CONNECT_TIMEOUT_MILLIS = 750;
    private static final int EXIT_READ_TIMEOUT_MILLIS = 1_000;

    private static volatile ConcertBookingClient instance;

    private final String host;
    private final int port;

    public static ConcertBookingClient getInstance() {
        String resolvedHost = TcpConnectionSettings.resolveClientHost();
        int resolvedPort = TcpConnectionSettings.resolvePort();
        ConcertBookingClient currentInstance = instance;

        if (currentInstance == null
                || !currentInstance.host.equals(resolvedHost)
                || currentInstance.port != resolvedPort) {
            synchronized (ConcertBookingClient.class) {
                currentInstance = instance;
                if (currentInstance == null
                        || !currentInstance.host.equals(resolvedHost)
                        || currentInstance.port != resolvedPort) {
                    currentInstance = new ConcertBookingClient(resolvedHost, resolvedPort);
                    instance = currentInstance;
                }
            }
        }

        return currentInstance;
    }

    public ConcertBookingClient(String host, int port) {
        this.host = host == null || host.isBlank() ? TcpConnectionSettings.DEFAULT_CLIENT_HOST : host;
        this.port = port <= 0 ? TcpConnectionSettings.DEFAULT_PORT : port;
    }

    public boolean isServerReachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    public boolean userExists(String username) {
        Respuesta response = send(new ClientRequest(RequestType.CHECK_USER_EXISTS)
                .add("username", username));
        validateResponse(response);
        Object exists = response.getResultado("exists");
        return exists instanceof Boolean && (Boolean) exists;
    }

    public AuthClientResult authenticateOrRegister(String username, String password) {
        Respuesta response = send(new ClientRequest(RequestType.AUTHENTICATE_OR_REGISTER)
                .add("username", username)
                .add("password", password));

        if (!Boolean.TRUE.equals(response.getEstado())) {
            return AuthClientResult.failure(response.getMensaje());
        }

        User user = (User) response.getResultado("user");
        boolean newlyRegistered = Boolean.TRUE.equals(response.getResultado("newlyRegistered"));
        return AuthClientResult.success(response.getMensaje(), newlyRegistered, user);
    }

    public List<Zone> getZones() {
        Respuesta response = send(new ClientRequest(RequestType.GET_ZONES));
        validateResponse(response);
        @SuppressWarnings("unchecked")
        List<Zone> zones = (List<Zone>) response.getResultado("zones");
        return zones == null ? List.of() : new ArrayList<>(zones);
    }

    public List<ZoneSummary> getZoneSummaries() {
        try {
            Respuesta response = send(new ClientRequest(RequestType.GET_ZONE_SUMMARIES));
            validateResponse(response);
            @SuppressWarnings("unchecked")
            List<ZoneSummary> summaries = (List<ZoneSummary>) response.getResultado("zoneSummaries");
            return summaries == null ? List.of() : new ArrayList<>(summaries);
        } catch (IllegalStateException ex) {
            return getZones().stream()
                    .map(zone -> new ZoneSummary(
                    zone.getName(),
                    zone.getAvailableSeats(),
                    zone.getReservedSeats(),
                    zone.getSoldSeats()
            ))
                    .toList();
        }
    }

    public Optional<Zone> getZone(String zoneName) {
        Respuesta response = send(new ClientRequest(RequestType.GET_ZONE)
                .add("zoneName", zoneName));
        if (!Boolean.TRUE.equals(response.getEstado())) {
            return Optional.empty();
        }
        return Optional.ofNullable((Zone) response.getResultado("zone"));
    }

    public Optional<Reservation> getActiveReservation(String username) {
        Respuesta response = send(new ClientRequest(RequestType.GET_ACTIVE_RESERVATION)
                .add("username", username));
        validateResponse(response);
        return Optional.ofNullable((Reservation) response.getResultado("reservation"));
    }

    public ReservationResult toggleSeat(String username, String zoneName, String seatId) {
        Respuesta response = send(new ClientRequest(RequestType.TOGGLE_SEAT)
                .add("username", username)
                .add("zoneName", zoneName)
                .add("seatId", seatId));
        return toReservationResult(response);
    }

    public ReservationResult reserveSeats(String username, String zoneName, List<String> seatIds) {
        Respuesta response = send(new ClientRequest(RequestType.RESERVE_SEATS)
                .add("username", username)
                .add("zoneName", zoneName)
                .add("seatIds", new ArrayList<>(seatIds)));
        return toReservationResult(response);
    }

    public ReservationResult confirmPurchase(String reservationId, String username) {
        Respuesta response = send(new ClientRequest(RequestType.CONFIRM_PURCHASE)
                .add("reservationId", reservationId)
                .add("username", username));
        return toReservationResult(response);
    }

    public ReservationResult cancelReservation(String reservationId, String username) {
        Respuesta response = send(new ClientRequest(RequestType.CANCEL_RESERVATION)
                .add("reservationId", reservationId)
                .add("username", username));
        return toReservationResult(response);
    }

    public void releaseActiveReservationOnExit(String username) {
        if (username == null || username.isBlank()) {
            return;
        }

        try {
            send(
                    new ClientRequest(RequestType.RELEASE_ACTIVE_RESERVATION_ON_EXIT)
                            .add("username", username),
                    EXIT_CONNECT_TIMEOUT_MILLIS,
                    EXIT_READ_TIMEOUT_MILLIS
            );
        } catch (IllegalStateException ignored) {
            // Si el cliente se esta cerrando y el servidor no responde, el TTL
            // sigue siendo el respaldo para liberar asientos temporales.
        }
    }

    public List<LogEntry> getLogs() {
        Respuesta response = send(new ClientRequest(RequestType.GET_LOGS));
        validateResponse(response);
        @SuppressWarnings("unchecked")
        List<LogEntry> logs = (List<LogEntry>) response.getResultado("logs");
        return logs == null ? List.of() : new ArrayList<>(logs);
    }

    private ReservationResult toReservationResult(Respuesta response) {
        if (!Boolean.TRUE.equals(response.getEstado())) {
            return ReservationResult.failure(response.getMensaje());
        }

        return ReservationResult.success(
                response.getMensaje(),
                (Reservation) response.getResultado("reservation")
        );
    }

    private void validateResponse(Respuesta response) {
        if (!Boolean.TRUE.equals(response.getEstado())) {
            throw new IllegalStateException(response.getMensaje());
        }
    }

    private Respuesta send(ClientRequest request) {
        return send(request, CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS);
    }

    private Respuesta send(ClientRequest request, int connectTimeoutMillis, int readTimeoutMillis) {
        try (Socket socket = new Socket()) {
            // Cada operacion abre una conexion corta. Para este proyecto es
            // suficiente y facilita probar varios clientes independientes.
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMillis);
            socket.setSoTimeout(readTimeoutMillis);

            try (ObjectOutputStream output = new ObjectOutputStream(socket.getOutputStream());
                    ObjectInputStream input = new ObjectInputStream(socket.getInputStream())) {
                output.flush();
                output.writeObject(request);
                output.flush();

                Object response = input.readObject();
                if (response instanceof Respuesta) {
                    return (Respuesta) response;
                }

                throw new IllegalStateException("El servidor respondio con un formato invalido.");
            }
        } catch (IOException ex) {
            throw new IllegalStateException("No fue posible conectar con el servidor TCP.", ex);
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("La respuesta del servidor no pudo interpretarse.", ex);
        }
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public static class AuthClientResult {

        private final boolean successful;
        private final String message;
        private final boolean newlyRegistered;
        private final User user;

        public AuthClientResult(boolean successful, String message, boolean newlyRegistered, User user) {
            this.successful = successful;
            this.message = message;
            this.newlyRegistered = newlyRegistered;
            this.user = user;
        }

        public static AuthClientResult success(String message, boolean newlyRegistered, User user) {
            return new AuthClientResult(true, message, newlyRegistered, user);
        }

        public static AuthClientResult failure(String message) {
            return new AuthClientResult(false, message, false, null);
        }

        public boolean successful() {
            return successful;
        }

        public String message() {
            return message;
        }

        public boolean newlyRegistered() {
            return newlyRegistered;
        }

        public User user() {
            return user;
        }
    }
}
