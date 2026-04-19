package cr.ac.una.concurrentconcertbookingsystem.network;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

public class ConcertBookingServer {

    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 5050;

    private static final class Holder {

        private static final ConcertBookingServer INSTANCE = new ConcertBookingServer(
                ReservationManager.getInstance(),
                UserManager.getInstance(),
                ConcurrentLog.getInstance(),
                DEFAULT_HOST,
                DEFAULT_PORT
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
            System.out.println("El puerto TCP " + port + " ya está en uso. Se asumirá que otro servidor ya está activo.");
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

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket clientSocket = serverSocket.accept();
                requestExecutor.execute(() -> handleClient(clientSocket));
            } catch (SocketException ex) {
                if (running.get()) {
                    concurrentLog.append("El servidor TCP sufrió una interrupción inesperada: " + ex.getMessage());
                }
                return;
            } catch (IOException ex) {
                concurrentLog.append("Error al aceptar una conexión TCP: " + ex.getMessage());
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
            if (incoming instanceof ClientRequest request) {
                response = processRequest(request);
            } else {
                response = failure("La solicitud TCP recibida no es válida.");
            }

            output.writeObject(response);
            output.flush();
        } catch (EOFException ignored) {
            // El cliente cerró la conexión sin enviar datos completos.
        } catch (IOException | ClassNotFoundException ex) {
            concurrentLog.append("Error al procesar una conexión TCP: " + ex.getMessage());
        }
    }

    private Respuesta processRequest(ClientRequest request) {
        if (request == null || request.getType() == null) {
            return failure("La solicitud no especifica una operación válida.");
        }

        if (request.getType() != RequestType.CHECK_USER_EXISTS
                && request.getType() != RequestType.AUTHENTICATE_OR_REGISTER
                && request.getType() != RequestType.GET_LOGS) {
            reservationManager.releaseExpiredReservations();
        }

        return switch (request.getType()) {
            case CHECK_USER_EXISTS -> handleCheckUserExists(request);
            case AUTHENTICATE_OR_REGISTER -> handleAuthenticate(request);
            case GET_ZONES -> success("Zonas consultadas correctamente.", "zones",
                    new ArrayList<>(reservationManager.getZoneSnapshots()));
            case GET_ZONE -> handleGetZone(request);
            case GET_ACTIVE_RESERVATION -> handleGetActiveReservation(request);
            case RESERVE_SEATS -> handleReserve(request);
            case CONFIRM_PURCHASE -> handleConfirmPurchase(request);
            case CANCEL_RESERVATION -> handleCancelReservation(request);
            case GET_LOGS -> success("Bitácora consultada correctamente.", "logs",
                    new ArrayList<LogEntry>(concurrentLog.getEntriesNewestFirst()));
        };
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

    private ThreadFactory createWorkerFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "concert-booking-server-worker");
            thread.setDaemon(true);
            return thread;
        };
    }
}
