package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.model.PurchaseTicketData;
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
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.util.Duration;

/**
 * Controlador de la pantalla donde el usuario selecciona zona, reserva,
 * compra o cancela entradas.
 * Las llamadas al servidor se hacen en segundo plano para no congelar JavaFX.
 */
public class ReservationController extends Controller implements Initializable {

    private static final DateTimeFormatter EXPIRATION_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    @FXML
    private Label userLabel;
    @FXML
    private Label eventStatusLabel;
    @FXML
    private ComboBox<String> zoneComboBox;
    @FXML
    private TextField selectedSeatsField;
    @FXML
    private Label reservationStatusLabel;
    @FXML
    private Label reservationCountdownLabel;
    @FXML
    private Button selectSeatsButton;
    @FXML
    private Button reserveButton;
    @FXML
    private Button buyButton;
    @FXML
    private Button cancelReservationButton;
    @FXML
    private Label systemMessageLabel;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final List<String> selectedSeats = new ArrayList<>();
    private final Clock countdownClock = Clock.systemDefaultZone();

    private boolean hasActiveReservation;
    private boolean operationInProgress;
    private boolean listenersConfigured;
    private boolean suppressZoneListener;
    private String currentReservationId;
    private Instant currentReservationExpiration;
    private Timeline reservationCountdownTimeline;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        if (!listenersConfigured) {
            configureZoneListener();
            listenersConfigured = true;
        }
    }

    @Override
    public String getViewName() {
        return "ReservationView";
    }

    @Override
    public void initialize() {
        configureInitialState();
        loadFallbackZones();
        loadInitialReservationDataAsync();
        updateButtonsState();
    }

    @FXML
    private void handleSelectSeats(ActionEvent event) {
        if (!validateZoneSelected()) {
            systemMessageLabel.setText("Debe seleccionar una zona antes de elegir asientos.");
            return;
        }

        FlowController.getInstance().goViewInWindowModalWithAction(
                "SeatSelectionView",
                getStage(),
                false,
                zoneComboBox.getValue()
        );

        SeatSelectionController controller = (SeatSelectionController) FlowController
                .getInstance()
                .getController("SeatSelectionView");

        List<String> seats = controller.getSelectedSeats();
        if (seats == null || seats.isEmpty()) {
            systemMessageLabel.setText("No se seleccionaron asientos.");
            return;
        }

        selectedSeats.clear();
        selectedSeats.addAll(seats);
        selectedSeatsField.setText(formatSelectedSeats(selectedSeats));
        systemMessageLabel.setText("Asientos listos para enviarse al servidor.");
        updateButtonsState();
    }

    @FXML
    private void handleReserve(ActionEvent event) {
        String currentUser = currentUser();
        if (currentUser == null) {
            systemMessageLabel.setText("No hay un usuario activo en el sistema.");
            return;
        }

        if (!validateZoneSelected()) {
            systemMessageLabel.setText("Debe seleccionar una zona.");
            return;
        }

        if (selectedSeats.isEmpty()) {
            systemMessageLabel.setText("Debe seleccionar al menos un asiento.");
            return;
        }

        executeReservationOperation(
                () -> new ReservationActionResult(
                        tcpClient.reserveSeats(currentUser, zoneComboBox.getValue(), new ArrayList<>(selectedSeats)),
                        Thread.currentThread().getName()
                ),
                result -> {
                    if (result.reservationResult().successful() && result.reservationResult().reservation() != null) {
                        Reservation reservation = result.reservationResult().reservation();
                        hasActiveReservation = true;
                        applyReservationToView(reservation);
                    } else {
                        restoreReservationStateFromServer();
                    }

                    logAsyncOperation(result);
                    systemMessageLabel.setText(formatResultMessage(result));
                }
        );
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
                        clearInactiveReservationState("Compra confirmada", false);
                    } else {
                        restoreReservationStateFromServer();
                    }

                    logAsyncOperation(result);
                    systemMessageLabel.setText(formatResultMessage(result));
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
                        clearInactiveReservationState("Sin reserva activa", false);
                    } else {
                        restoreReservationStateFromServer();
                    }

                    logAsyncOperation(result);
                    systemMessageLabel.setText(formatResultMessage(result));
                }
        );
    }

    private void handleBack(ActionEvent event) {
        stopReservationCountdown();
        FlowController.getInstance().goView("PrincipalView");
    }

    private void configureInitialState() {
        String currentUser = currentUser();
        userLabel.setText("Usuario: " + (currentUser == null ? "Sin sesion" : currentUser));
        eventStatusLabel.setText("Evento: ACTIVO");
        reservationStatusLabel.setText("Sin reserva activa");
        resetReservationCountdownLabel();
        systemMessageLabel.setText("Listo.");
        hasActiveReservation = false;
        operationInProgress = false;
        currentReservationId = null;
        currentReservationExpiration = null;
        stopReservationCountdown();
        clearSeatSelection();
    }

    private void configureZoneListener() {
        zoneComboBox.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (suppressZoneListener || operationInProgress || hasActiveReservation) {
                return;
            }

            clearSeatSelection();

            if (newValue == null || newValue.isBlank()) {
                systemMessageLabel.setText("Listo.");
            } else {
                systemMessageLabel.setText("Zona seleccionada: " + newValue);
            }

            updateButtonsState();
        });
    }

    private void loadZonesFromServer() {
        try {
            List<String> zones = tcpClient.getZones().stream()
                    .map(Zone::getName)
                    .toList();
            zoneComboBox.setItems(FXCollections.observableArrayList(zones));
        } catch (IllegalStateException ex) {
            zoneComboBox.setItems(FXCollections.observableArrayList("VIP", "Preferencial", "General"));
            systemMessageLabel.setText("No fue posible consultar las zonas del servidor.");
        }
    }

    private void loadFallbackZones() {
        zoneComboBox.setItems(FXCollections.observableArrayList("VIP", "Preferencial", "General"));
        systemMessageLabel.setText("Cargando informacion de reservas...");
    }

    private void loadInitialReservationDataAsync() {
        String currentUser = currentUser();
        // La consulta inicial puede tardar por TCP, por eso se ejecuta fuera
        // del hilo grafico y luego se actualiza la pantalla con Platform.runLater.
        CompletableFuture
                .supplyAsync(() -> fetchInitialReservationData(currentUser))
                .whenComplete((data, throwable) -> Platform.runLater(() -> {
                    if (throwable != null || data == null) {
                        systemMessageLabel.setText("No fue posible consultar el estado inicial del servidor.");
                        updateButtonsState();
                        return;
                    }

                    zoneComboBox.setItems(FXCollections.observableArrayList(data.zones()));

                    if (data.activeReservation().isPresent()) {
                        hasActiveReservation = true;
                        applyReservationToView(data.activeReservation().get());
                    } else {
                        clearInactiveReservationState("Sin reserva activa", false);
                    }

                    systemMessageLabel.setText("Listo.");
                    updateButtonsState();
                }));
    }

    private InitialReservationData fetchInitialReservationData(String currentUser) {
        List<String> zones = tcpClient.getZones().stream()
                .map(Zone::getName)
                .toList();
        Optional<Reservation> activeReservation = currentUser == null
                ? Optional.empty()
                : tcpClient.getActiveReservation(currentUser);
        return new InitialReservationData(zones, activeReservation);
    }

    private void restoreReservationStateFromServer() {
        String currentUser = currentUser();
        if (currentUser == null) {
            return;
        }

        try {
            Optional<Reservation> activeReservation = tcpClient.getActiveReservation(currentUser);
            if (activeReservation.isPresent()) {
                hasActiveReservation = true;
                applyReservationToView(activeReservation.get());
                return;
            }

            clearInactiveReservationState("Sin reserva activa", false);
        } catch (IllegalStateException ex) {
            clearInactiveReservationState("Sin reserva activa", false);
            systemMessageLabel.setText("No fue posible consultar la reserva activa en el servidor.");
        }
    }

    private void applyReservationToView(Reservation reservation) {
        hasActiveReservation = true;
        suppressZoneListener = true;
        try {
            zoneComboBox.setValue(reservation.getZoneName());
        } finally {
            suppressZoneListener = false;
        }

        selectedSeats.clear();
        selectedSeats.addAll(reservation.getSeats());
        selectedSeatsField.setText(formatSelectedSeats(selectedSeats));
        currentReservationId = reservation.getReservationId();
        reservationStatusLabel.setText(buildReservationStatus(reservation));
        currentReservationExpiration = reservation.getExpiresInstant();
        updateReservationCountdownLabel();
        startReservationCountdown();
    }

    private void clearInactiveReservationState(String statusMessage, boolean clearZoneSelection) {
        hasActiveReservation = false;
        currentReservationId = null;
        currentReservationExpiration = null;
        stopReservationCountdown();
        reservationStatusLabel.setText(statusMessage);
        resetReservationCountdownLabel();
        clearSeatSelection();

        if (clearZoneSelection) {
            suppressZoneListener = true;
            try {
                zoneComboBox.setValue(null);
            } finally {
                suppressZoneListener = false;
            }
        }
    }

    private void executeReservationOperation(Supplier<ReservationActionResult> operation,
            Consumer<ReservationActionResult> onCompleted) {
        setOperationInProgress(true, "Procesando solicitud contra el servidor TCP...");
        // Todas las operaciones de reserva pasan por este metodo para dejar los
        // botones bloqueados mientras el servidor responde.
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

    private void clearSeatSelection() {
        selectedSeats.clear();
        selectedSeatsField.clear();
    }

    private boolean validateZoneSelected() {
        return zoneComboBox.getValue() != null && !zoneComboBox.getValue().isBlank();
    }

    private String currentUser() {
        Object currentUser = AppContext.getInstance().get("currentUser");
        if (currentUser instanceof String) {
            String username = (String) currentUser;
            if (!username.isBlank()) {
                return username;
            }
        }
        return null;
    }

    private String formatSelectedSeats(List<String> seats) {
        return seats.stream().collect(Collectors.joining(", "));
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

        // El contador es solo informativo; el servidor es quien decide si una
        // reserva sigue vigente al comprar o cancelar.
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
        if (reservationCountdownLabel != null) {
            reservationCountdownLabel.setText("Tiempo restante: --:--");
        }
    }

    private void refreshReservationStateAsync() {
        String currentUser = currentUser();
        if (operationInProgress || currentUser == null) {
            return;
        }

        // Cuando el contador llega a cero se consulta el servidor para reflejar
        // el estado real de la reserva.
        CompletableFuture
                .supplyAsync(() -> tcpClient.getActiveReservation(currentUser))
                .whenComplete((activeReservation, throwable) -> Platform.runLater(() -> {
                    if (throwable != null) {
                        resetReservationCountdownLabel();
                        systemMessageLabel.setText("La reserva llego a su tiempo limite y no se pudo refrescar el estado.");
                    } else if (activeReservation != null && activeReservation.isPresent()) {
                        applyReservationToView(activeReservation.get());
                    } else {
                        clearInactiveReservationState("Sin reserva activa", false);
                        systemMessageLabel.setText("La reserva expiro por tiempo limite.");
                    }
                    updateButtonsState();
                }));
    }

    private String formatResultMessage(ReservationActionResult result) {
        return result.reservationResult().message();
    }

    private void showPurchaseTicket(Reservation reservation, String currentUser) {
        if (reservation == null) {
            return;
        }

        PurchaseTicketData ticketData = new PurchaseTicketData(
                currentUser,
                reservation.getZoneName(),
                reservation.getSeats(),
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
        boolean hasZone = validateZoneSelected();
        boolean hasSeats = !selectedSeats.isEmpty();

        zoneComboBox.setDisable(operationInProgress || hasActiveReservation);
        selectSeatsButton.setDisable(operationInProgress || hasActiveReservation || !hasZone);
        reserveButton.setDisable(operationInProgress || hasActiveReservation || !(hasZone && hasSeats));
        buyButton.setDisable(operationInProgress || !hasActiveReservation);
        cancelReservationButton.setDisable(operationInProgress || !hasActiveReservation);
    }

    private static final class ReservationActionResult {

        private final ReservationResult reservationResult;
        private final String workerThread;

        private ReservationActionResult(ReservationResult reservationResult, String workerThread) {
            this.reservationResult = reservationResult;
            this.workerThread = workerThread;
        }

        private ReservationResult reservationResult() {
            return reservationResult;
        }

        private String workerThread() {
            return workerThread;
        }
    }

    private static final class InitialReservationData {

        private final List<String> zones;
        private final Optional<Reservation> activeReservation;

        private InitialReservationData(List<String> zones, Optional<Reservation> activeReservation) {
            this.zones = zones == null || zones.isEmpty() ? List.of("VIP", "Preferencial", "General") : zones;
            this.activeReservation = activeReservation == null ? Optional.empty() : activeReservation;
        }

        private List<String> zones() {
            return zones;
        }

        private Optional<Reservation> activeReservation() {
            return activeReservation;
        }
    }
}
