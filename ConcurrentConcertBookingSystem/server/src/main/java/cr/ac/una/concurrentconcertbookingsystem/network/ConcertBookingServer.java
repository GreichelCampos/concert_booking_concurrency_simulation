package cr.ac.una.concurrentconcertbookingsystem.network;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.service.AuthResult;
import cr.ac.una.concurrentconcertbookingsystem.service.ConcurrentLog;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationManager;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.service.UserManager;
import cr.ac.una.concurrentconcertbookingsystem.util.Respuesta;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Servidor TCP del sistema de reservas.
 * Recibe solicitudes de varios clientes y delega las operaciones al manager,
 * que es donde se protege la concurrencia de reservas y compras.
 */
public class ConcertBookingServer {

    public static final String DEFAULT_HOST = TcpConnectionSettings.DEFAULT_SERVER_BIND_HOST;
    public static final int DEFAULT_PORT = TcpConnectionSettings.DEFAULT_PORT;

    private static final class Holder {

        private static final ConcertBookingServer INSTANCE = new ConcertBookingServer(
                ReservationManager.getInstance(),
                UserManager.getInstance(),
                ConcurrentLog.getInstance(),
                TcpConnectionSettings.resolveServerBindHost(),
                TcpConnectionSettings.resolvePort()
        );
    }

    private final ReservationManager reservationManager;
    private final UserManager userManager;
    private final ConcurrentLog concurrentLog;
    private final String host;
    private final int port;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ExecutorService requestExecutor = Executors.newCachedThreadPool(createWorkerFactory());

    private volatile ServerSocket serverSocket;
    private volatile Thread acceptThread;
    private volatile boolean embeddedServerStarted;

    public static ConcertBookingServer getInstance() {
        return Holder.INSTANCE;
    }

    public ConcertBookingServer(ReservationManager reservationManager, UserManager userManager,
            ConcurrentLog concurrentLog, String host, int port) {
        this.reservationManager = reservationManager;
        this.userManager = userManager;
        this.concurrentLog = concurrentLog;
        this.host = host == null || host.isBlank() ? DEFAULT_HOST : host;
        this.port = port <= 0 ? DEFAULT_PORT : port;
    }

    public synchronized void start() {
        if (running.get()) {
            return;
        }

        try {
            // Se levanta un socket local para simular varios clientes JavaFX
            // conectados contra el mismo estado del concierto.
            ServerSocket socket = new ServerSocket();
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(InetAddress.getByName(host), port));
            serverSocket = socket;
            running.set(true);
            embeddedServerStarted = true;
            acceptThread = new Thread(this::acceptLoop, "concert-booking-server-acceptor");
            acceptThread.setDaemon(true);
            acceptThread.start();
        } catch (BindException ex) {
            embeddedServerStarted = false;
            System.out.println("El puerto TCP " + port + " ya esta en uso. Se asumira que otro servidor ya esta activo.");
        } catch (IOException ex) {
            throw new IllegalStateException("No fue posible iniciar el servidor TCP.", ex);
        }
    }

    public synchronized void stop() {
        if (!embeddedServerStarted) {
            return;
        }

        running.set(false);
        closeQuietly(serverSocket);
        serverSocket = null;

        if (acceptThread != null) {
            acceptThread.interrupt();
            acceptThread = null;
        }

        requestExecutor.shutdownNow();
        reservationManager.close();
        embeddedServerStarted = false;
    }

    public boolean isEmbeddedServerStarted() {
        return embeddedServerStarted;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket clientSocket = serverSocket.accept();
                // Cada conexion se atiende en un hilo del pool para permitir
                // pruebas de concurrencia reales.
                requestExecutor.execute(() -> handleClient(clientSocket));
            } catch (SocketException ex) {
                if (running.get()) {
                    concurrentLog.append(concurrentLog.createEntry(
                            "SYSTEM",
                            "TCP_ACCEPTOR_INTERRUPTED",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "INFO",
                            "El servidor TCP sufrio una interrupcion inesperada: " + ex.getMessage()
                    ));
                }
                return;
            } catch (IOException ex) {
                concurrentLog.append(concurrentLog.createEntry(
                        "SYSTEM",
                        "TCP_ACCEPT_ERROR",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "REJECTED",
                        "Error al aceptar una conexion TCP: " + ex.getMessage()
                ));
            }
        }
    }

    private void handleClient(Socket clientSocket) {
        try (Socket socket = clientSocket;
                ObjectOutputStream output = new ObjectOutputStream(socket.getOutputStream());
                ObjectInputStream input = new ObjectInputStream(socket.getInputStream())) {
            output.flush();
            Object incoming = input.readObject();

            Respuesta response;
            if (incoming instanceof ClientRequest) {
                response = processRequest((ClientRequest) incoming);
            } else {
                response = failure("La solicitud TCP recibida no es valida.");
            }

            output.writeObject(response);
            output.flush();
        } catch (EOFException ignored) {
            // El cliente cerro la conexion sin enviar datos completos.
        } catch (IOException ex) {
            if (shouldIgnoreConnectionError(ex)) {
                return;
            }
            concurrentLog.append(concurrentLog.createEntry(
                    "SYSTEM",
                    "TCP_PROCESS_ERROR",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "REJECTED",
                    "Error al procesar una conexion TCP: " + ex.getMessage()
            ));
        } catch (ClassNotFoundException ex) {
            concurrentLog.append(concurrentLog.createEntry(
                    "SYSTEM",
                    "TCP_PROCESS_ERROR",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "REJECTED",
                    "Error al procesar una conexion TCP: " + ex.getMessage()
            ));
        }
    }

    private Respuesta processRequest(ClientRequest request) {
        if (request == null || request.getType() == null) {
            return failure("La solicitud no especifica una operacion valida.");
        }

        // Antes de operar con asientos se limpian reservas vencidas para que
        // el cliente trabaje con disponibilidad actual.
        if (request.getType() != RequestType.CHECK_USER_EXISTS
                && request.getType() != RequestType.AUTHENTICATE_OR_REGISTER
                && request.getType() != RequestType.GET_LOGS) {
            reservationManager.refreshZonesFromDiskIfChanged();
            reservationManager.releaseExpiredReservations();
        }

        switch (request.getType()) {
            case CHECK_USER_EXISTS:
                return handleCheckUserExists(request);
            case AUTHENTICATE_OR_REGISTER:
                return handleAuthenticate(request);
            case GET_ZONE_SUMMARIES:
                return success("Resumen de zonas consultado correctamente.", "zoneSummaries",
                        new ArrayList<>(reservationManager.getZoneSummaries()));
            case GET_ZONES:
                return success("Zonas consultadas correctamente.", "zones",
                        new ArrayList<>(reservationManager.getZoneSnapshots()));
            case GET_ZONE:
                return handleGetZone(request);
            case GET_ACTIVE_RESERVATION:
                return handleGetActiveReservation(request);
            case TOGGLE_SEAT:
                return handleToggleSeat(request);
            case RESERVE_SEATS:
                return handleReserve(request);
            case CONFIRM_PURCHASE:
                return handleConfirmPurchase(request);
            case CANCEL_RESERVATION:
                return handleCancelReservation(request);
            case RELEASE_ACTIVE_RESERVATION_ON_EXIT:
                return handleReleaseActiveReservationOnExit(request);
            case GET_LOGS:
                return success("Bitacora consultada correctamente.", "logs",
                        new ArrayList<LogEntry>(concurrentLog.getEntriesNewestFirst()));
            default:
                return failure("La solicitud no especifica una operacion valida.");
        }
    }

    private Respuesta handleCheckUserExists(ClientRequest request) {
        boolean exists = userManager.exists(request.getString("username"));
        return success("Consulta de usuario realizada.", "exists", exists);
    }

    private Respuesta handleAuthenticate(ClientRequest request) {
        AuthResult result = userManager.authenticateOrRegister(
                request.getString("username"),
                request.getString("password")
        );

        if (!result.successful()) {
            return failure(result.message());
        }

        Respuesta response = success(result.message(), "user", result.user());
        response.setResultado("newlyRegistered", result.newlyRegistered());
        return response;
    }

    private Respuesta handleGetZone(ClientRequest request) {
        return reservationManager.getZoneSnapshot(request.getString("zoneName"))
                .map(zone -> success("Zona consultada correctamente.", "zone", zone))
                .orElseGet(() -> failure("La zona solicitada no existe."));
    }

    private Respuesta handleGetActiveReservation(ClientRequest request) {
        Reservation reservation = reservationManager
                .findActiveReservationByUsername(request.getString("username"))
                .orElse(null);
        return success("Consulta de reserva completada.", "reservation", reservation);
    }

    private Respuesta handleToggleSeat(ClientRequest request) {
        ReservationResult result = reservationManager.toggleSeat(
                request.getString("username"),
                request.getString("zoneName"),
                request.getString("seatId")
        );
        return buildReservationResponse(result);
    }

    @SuppressWarnings("unchecked")
    private Respuesta handleReserve(ClientRequest request) {
        List<String> seatIds = (List<String>) request.get("seatIds");
        ReservationResult result = reservationManager.reserveSeats(
                request.getString("username"),
                request.getString("zoneName"),
                seatIds
        );
        return buildReservationResponse(result);
    }

    private Respuesta handleConfirmPurchase(ClientRequest request) {
        ReservationResult result = reservationManager.confirmPurchase(
                request.getString("reservationId"),
                request.getString("username")
        );
        return buildReservationResponse(result);
    }

    private Respuesta handleCancelReservation(ClientRequest request) {
        ReservationResult result = reservationManager.cancelReservation(
                request.getString("reservationId"),
                request.getString("username")
        );
        return buildReservationResponse(result);
    }

    private Respuesta handleReleaseActiveReservationOnExit(ClientRequest request) {
        ReservationResult result = reservationManager.releaseActiveReservationOnExit(
                request.getString("username")
        );
        return buildReservationResponse(result);
    }

    private Respuesta buildReservationResponse(ReservationResult result) {
        if (!result.successful()) {
            return failure(result.message());
        }

        return success(result.message(), "reservation", result.reservation());
    }

    private Respuesta success(String message, String key, Object value) {
        Respuesta response = new Respuesta(true, message, null);
        response.setResultado(key, value);
        return response;
    }

    private Respuesta failure(String message) {
        return new Respuesta(false, message, message);
    }

    private void closeQuietly(ServerSocket socket) {
        if (socket == null) {
            return;
        }

        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private boolean shouldIgnoreConnectionError(IOException ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return false;
        }

        String normalizedMessage = normalizeMessage(message);
        return normalizedMessage.contains("se ha anulado una conexion establecida por el software en su equipo host")
                || normalizedMessage.contains("an existing connection was forcibly closed by the remote host")
                || normalizedMessage.contains("connection reset")
                || normalizedMessage.contains("connection aborted");
    }

    private String normalizeMessage(String message) {
        return Normalizer.normalize(message, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase();
    }

    private ThreadFactory createWorkerFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "concert-booking-server-worker");
            thread.setDaemon(true);
            return thread;
        };
    }
}
