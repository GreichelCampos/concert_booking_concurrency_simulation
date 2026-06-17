package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.PurchaseTicketData;
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.AnchorPane;
import javafx.util.Duration;

/**
 * Controlador principal de la gestion de reservas.
 * Refleja el estado real de la reserva activa y delega la seleccion multi-zona
 * al modal que trabaja directamente contra el servidor.
 */
public class ReservationController extends Controller implements Initializable {

    private static final DateTimeFormatter EXPIRATION_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final double RESERVATION_REFRESH_INTERVAL_SECONDS = 1.0;

    @FXML
    private AnchorPane rootPane;

    @FXML
    private Label userLabel;
    @FXML
    private Label eventStatusLabel;
    @FXML
    private Label zonesSummaryLabel;
    @FXML
    private TextField selectedSeatsField;
    @FXML
    private Label reservationStatusLabel;
    @FXML
    private Label reservationCountdownLabel;
    @FXML
    private Button selectSeatsButton;
    @FXML
    private Button buyButton;
    @FXML
    private Button cancelReservationButton;
    @FXML
    private Label systemMessageLabel;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final Clock countdownClock = Clock.systemDefaultZone();

    private boolean hasActiveReservation;
    private boolean operationInProgress;
    private String currentReservationId;
    private Instant currentReservationExpiration;
    private Timeline reservationCountdownTimeline;
    private Timeline reservationRefreshTimeline;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public String getViewName() {
        return "ReservationView";
    }

    @Override
    public void initialize() {
        configureInitialState();
        loadInitialReservationDataAsync();
        updateButtonsState();
        startReservationRefreshLoop();
    }

    @FXML
    private void handleSelectSeats(ActionEvent event) {
        String currentUser = currentUser();
        if (currentUser == null) {
            systemMessageLabel.setText("No hay un usuario activo en el sistema.");
            return;
        }

        FlowController.getInstance().goViewInWindowModal("SeatSelectionView", getStage(), false);
        boolean restored = restoreReservationStateFromServer(currentUser);
        systemMessageLabel.setText(restored
                ? "Reserva temporal actualizada desde el servidor."
                : "No hay reserva activa despues de cerrar la seleccion.");
        updateButtonsState();
    }

    @FXML
    private void handleBuy(ActionEvent event) {
        String currentUser = currentUser();
        if (currentUser == null) {
            systemMessageLabel.setText("No hay un usuario activo en el sistema.");
            return;
        }

        if (currentReservationId == null || currentReservationId.isBlank()) {
            systemMessageLabel.setText("No hay una reserva activa para comprar.");
            return;
        }

        executeReservationOperation(
                () -> new ReservationActionResult(
                        tcpClient.confirmPurchase(currentReservationId, currentUser),
                        Thread.currentThread().getName()
                ),
                result -> {
                    if (result.reservationResult().successful()) {
                        showPurchaseTicket(result.reservationResult().reservation(), currentUser);
                        clearInactiveReservationState("Compra confirmada");
                    } else {
                        restoreReservationStateFromServer(currentUser);
                    }

                    logAsyncOperation(result);
                    systemMessageLabel.setText(result.reservationResult().message());
                }
        );
    }

    @FXML
    private void handleCancelReservation(ActionEvent event) {
        String currentUser = currentUser();
        if (currentUser == null) {
            systemMessageLabel.setText("No hay un usuario activo en el sistema.");
            return;
        }

        if (currentReservationId == null || currentReservationId.isBlank()) {
            systemMessageLabel.setText("No hay una reserva activa para cancelar.");
            return;
        }

        executeReservationOperation(
                () -> new ReservationActionResult(
                        tcpClient.cancelReservation(currentReservationId, currentUser),
                        Thread.currentThread().getName()
                ),
                result -> {
                    if (result.reservationResult().successful()) {
                        clearInactiveReservationState("Sin reserva activa");
                    } else {
                        restoreReservationStateFromServer(currentUser);
                    }

                    logAsyncOperation(result);
                    systemMessageLabel.setText(result.reservationResult().message());
                }
        );
    }

    private void configureInitialState() {
        String currentUser = currentUser();
        userLabel.setText("Usuario: " + (currentUser == null ? "Sin sesion" : currentUser));
        eventStatusLabel.setText("Evento: ACTIVO");
        systemMessageLabel.setText("Cargando informacion de reservas...");
        clearInactiveReservationState("Sin reserva activa");
        operationInProgress = false;
    }

    private void loadInitialReservationDataAsync() {
        String currentUser = currentUser();
        CompletableFuture
                .supplyAsync(() -> currentUser == null ? Optional.<Reservation>empty() : tcpClient.getActiveReservation(currentUser))
                .whenComplete((activeReservation, throwable) -> Platform.runLater(() -> {
                    if (!isCurrentUser(currentUser)) {
                        return;
                    }

                    if (throwable != null) {
                        systemMessageLabel.setText("No fue posible consultar el estado inicial del servidor.");
                        updateButtonsState();
                        return;
                    }

                    Optional<Reservation> sanitizedReservation = sanitizeReservation(activeReservation, currentUser);
                    if (sanitizedReservation.isPresent()) {
                        applyReservationToView(sanitizedReservation.get());
                        systemMessageLabel.setText("Se cargo tu reserva activa desde el servidor.");
                    } else {
                        clearInactiveReservationState("Sin reserva activa");
                        systemMessageLabel.setText("No tienes una reserva activa en este momento.");
                    }
                    updateButtonsState();
                }));
    }

    private boolean restoreReservationStateFromServer(String currentUser) {
        if (currentUser == null || currentUser.isBlank()) {
            clearInactiveReservationState("Sin reserva activa");
            return false;
        }

        try {
            Optional<Reservation> activeReservation = sanitizeReservation(
                    tcpClient.getActiveReservation(currentUser),
                    currentUser
            );
            if (activeReservation.isPresent()) {
                applyReservationToView(activeReservation.get());
                return true;
            } else {
                clearInactiveReservationState("Sin reserva activa");
                return false;
            }
        } catch (IllegalStateException ex) {
            clearInactiveReservationState("Sin reserva activa");
            systemMessageLabel.setText("No fue posible consultar la reserva activa en el servidor.");
            return false;
        }
    }

    private void applyReservationToView(Reservation reservation) {
        hasActiveReservation = true;
        currentReservationId = reservation.getReservationId();
        currentReservationExpiration = reservation.getExpiresInstant();
        zonesSummaryLabel.setText(formatReservationZones(reservation));
        selectedSeatsField.setText(formatReservationSeats(reservation));
        reservationStatusLabel.setText(buildReservationStatus(reservation));
        updateReservationCountdownLabel();
        startReservationCountdown();
    }

    private void clearInactiveReservationState(String statusMessage) {
        hasActiveReservation = false;
        currentReservationId = null;
        currentReservationExpiration = null;
        stopReservationCountdown();
        zonesSummaryLabel.setText("Sin zonas seleccionadas");
        selectedSeatsField.clear();
        reservationStatusLabel.setText(statusMessage);
        resetReservationCountdownLabel();
    }

    private void executeReservationOperation(Supplier<ReservationActionResult> operation,
            Consumer<ReservationActionResult> onCompleted) {
        setOperationInProgress(true, "Procesando solicitud contra el servidor TCP...");
        CompletableFuture
                .supplyAsync(operation)
                .whenComplete((result, throwable) -> Platform.runLater(() -> {
                    setOperationInProgress(false, null);

                    if (throwable != null) {
                        Throwable cause = throwable.getCause() == null ? throwable : throwable.getCause();
                        systemMessageLabel.setText("Ocurrio un error al comunicarse con el servidor: " + cause.getMessage());
                        updateButtonsState();
                        return;
                    }

                    onCompleted.accept(result);
                    updateButtonsState();
                }));
    }

    private void setOperationInProgress(boolean inProgress, String message) {
        operationInProgress = inProgress;
        if (message != null) {
            systemMessageLabel.setText(message);
        }
        updateButtonsState();
    }

    private String currentUser() {
        Object currentUser = AppContext.getInstance().get("currentUser");
        if (currentUser instanceof String username && !username.isBlank()) {
            return username;
        }
        return null;
    }

    private String formatReservationZones(Reservation reservation) {
        List<String> segments = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : reservation.getSeatsByZone().entrySet()) {
            segments.add(entry.getKey() + " (" + entry.getValue().size() + ")");
        }
        return segments.isEmpty() ? "Sin zonas seleccionadas" : String.join(", ", segments);
    }

    private String formatReservationSeats(Reservation reservation) {
        List<String> segments = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : reservation.getSeatsByZone().entrySet()) {
            segments.add(entry.getKey() + ": " + String.join(", ", entry.getValue()));
        }
        return segments.isEmpty() ? "" : String.join(" | ", segments);
    }

    private String buildReservationStatus(Reservation reservation) {
        try {
            LocalDateTime expiration = LocalDateTime.ofInstant(reservation.getExpiresInstant(), ZoneId.systemDefault());
            return "Reserva activa hasta " + expiration.format(EXPIRATION_FORMAT);
        } catch (RuntimeException ex) {
            return "Reserva activa";
        }
    }

    private void startReservationCountdown() {
        stopReservationCountdown();
        if (currentReservationExpiration == null) {
            resetReservationCountdownLabel();
            return;
        }

        updateReservationCountdownLabel();
        reservationCountdownTimeline = new Timeline(
                new KeyFrame(Duration.seconds(1), event -> updateReservationCountdownLabel())
        );
        reservationCountdownTimeline.setCycleCount(Timeline.INDEFINITE);
        reservationCountdownTimeline.play();
    }

    private void stopReservationCountdown() {
        if (reservationCountdownTimeline != null) {
            reservationCountdownTimeline.stop();
            reservationCountdownTimeline = null;
        }
    }

    private void updateReservationCountdownLabel() {
        if (reservationCountdownLabel == null || currentReservationExpiration == null || !hasActiveReservation) {
            resetReservationCountdownLabel();
            return;
        }

        long remainingMillis = Math.max(0L, currentReservationExpiration.toEpochMilli() - Instant.now(countdownClock).toEpochMilli());
        long remainingSeconds = (remainingMillis + 999L) / 1000L;
        long minutes = remainingSeconds / 60L;
        long seconds = remainingSeconds % 60L;
        reservationCountdownLabel.setText(String.format("Tiempo restante: %02d:%02d", minutes, seconds));

        if (remainingMillis <= 0L) {
            stopReservationCountdown();
            refreshReservationStateAsync();
        }
    }

    private void resetReservationCountdownLabel() {
        reservationCountdownLabel.setText("Tiempo restante: --:--");
    }

    private void refreshReservationStateAsync() {
        String currentUser = currentUser();
        if (operationInProgress || currentUser == null || !isViewAttached()) {
            return;
        }

        boolean hadActiveReservationBeforeRefresh = hasActiveReservation;

        CompletableFuture
                .supplyAsync(() -> tcpClient.getActiveReservation(currentUser))
                .whenComplete((activeReservation, throwable) -> Platform.runLater(() -> {
                    if (!isCurrentUser(currentUser)) {
                        return;
                    }

                    if (throwable != null) {
                        resetReservationCountdownLabel();
                        systemMessageLabel.setText("La reserva llego a su tiempo limite y no se pudo refrescar el estado.");
                    } else {
                        Optional<Reservation> sanitizedReservation = sanitizeReservation(activeReservation, currentUser);
                        if (sanitizedReservation.isPresent()) {
                            applyReservationToView(sanitizedReservation.get());
                        } else {
                            clearInactiveReservationState("Sin reserva activa");
                            if (hadActiveReservationBeforeRefresh) {
                                systemMessageLabel.setText("La reserva expiro por tiempo limite.");
                            }
                        }
                    }
                    updateButtonsState();
                }));
    }

    private void startReservationRefreshLoop() {
        if (reservationRefreshTimeline != null) {
            reservationRefreshTimeline.stop();
        }

        reservationRefreshTimeline = new Timeline(
                new KeyFrame(Duration.seconds(RESERVATION_REFRESH_INTERVAL_SECONDS), event -> {
                    if (!isViewAttached()) {
                        stopReservationRefreshLoop();
                        return;
                    }
                    refreshReservationStateAsync();
                })
        );
        reservationRefreshTimeline.setCycleCount(Timeline.INDEFINITE);
        reservationRefreshTimeline.play();
    }

    private void stopReservationRefreshLoop() {
        if (reservationRefreshTimeline != null) {
            reservationRefreshTimeline.stop();
            reservationRefreshTimeline = null;
        }
    }

    private void showPurchaseTicket(Reservation reservation, String currentUser) {
        if (reservation == null) {
            return;
        }

        PurchaseTicketData ticketData = new PurchaseTicketData(
                currentUser,
                reservation.getZoneName(),
                reservation.getSeats(),
                reservation.getSeatsByZone(),
                LocalDateTime.now(),
                "Compra realizada con exito. Disfruta tu concierto."
        );

        AppContext.getInstance().set(PurchaseTicketController.CONTEXT_KEY, ticketData);
        FlowController.getInstance().goViewInWindowModal("PurchaseTicketView", getStage(), false);
    }

    private void logAsyncOperation(ReservationActionResult result) {
        System.out.println("[Reserva UI] " + result.reservationResult().message()
                + " | hilo=" + result.workerThread());
    }

    private void updateButtonsState() {
        boolean userAvailable = currentUser() != null;
        selectSeatsButton.setDisable(operationInProgress || !userAvailable);
        buyButton.setDisable(operationInProgress || !hasActiveReservation);
        cancelReservationButton.setDisable(operationInProgress || !hasActiveReservation);
    }

    private boolean isViewAttached() {
        return rootPane != null && rootPane.getScene() != null;
    }

    private Optional<Reservation> sanitizeReservation(Optional<Reservation> reservation, String expectedUser) {
        if (reservation == null || reservation.isEmpty() || expectedUser == null || expectedUser.isBlank()) {
            return Optional.empty();
        }

        Reservation activeReservation = reservation.get();
        if (!expectedUser.equals(activeReservation.getUsername())) {
            System.out.println("[Reserva UI] Se ignoro una reserva que no pertenece al usuario actual. esperado="
                    + expectedUser + " recibido=" + activeReservation.getUsername());
            return Optional.empty();
        }

        if (activeReservation.getExpiresInstant() != null
                && activeReservation.getExpiresInstant().isBefore(Instant.now(countdownClock))) {
            return Optional.empty();
        }

        return Optional.of(activeReservation);
    }

    private boolean isCurrentUser(String expectedUser) {
        String activeUser = currentUser();
        return expectedUser != null && expectedUser.equals(activeUser);
    }

    private record ReservationActionResult(ReservationResult reservationResult, String workerThread) {
    }
}
