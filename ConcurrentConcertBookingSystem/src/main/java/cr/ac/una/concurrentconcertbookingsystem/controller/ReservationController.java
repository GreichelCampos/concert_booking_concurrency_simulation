package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import cr.ac.una.concurrentconcertbookingsystem.util.Mensaje;
import java.net.URL;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.util.Duration;

public class ReservationController extends Controller implements Initializable {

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
    private Button backButton;
    @FXML
    private Label systemMessageLabel;

    private final List<String> selectedSeats = new ArrayList<>();
    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final Mensaje mensaje = new Mensaje();

    private boolean hasActiveReservation = false;
    private boolean purchaseCompleted = false;
    private boolean restoringReservationState = false;
    private boolean syncingReservationState = false;
    private String currentReservationId;
    private Timeline reservationCountdownTimeline;
    private Instant reservationExpirationTime;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // Required by JavaFX.
    }

    @Override
    public String getViewName() {
        return "ReservationView";
    }

    @FXML
    private void handleSelectSeats(ActionEvent event) {
        if (hasActiveReservation) {
            notifyWarning(
                    "Reserva activa",
                    "Confirme o cancele la reserva actual antes de seleccionar nuevos asientos."
            );
            return;
        }

        String selectedZone = zoneComboBox.getValue();
        if (selectedZone == null || selectedZone.isBlank()) {
            notifyWarning("Zona requerida", "Debe seleccionar una zona antes de elegir asientos.");
            return;
        }

        FlowController.getInstance().goViewInWindowModalWithAction(
                "SeatSelectionView",
                getStage(),
                false,
                selectedZone
        );

        SeatSelectionController controller = (SeatSelectionController) FlowController
                .getInstance()
                .getController("SeatSelectionView");

        List<String> seats = controller.getSelectedSeats();
        if (seats == null || seats.isEmpty()) {
            updateSystemMessage("No se seleccionaron asientos.");
            return;
        }

        selectedSeats.clear();
        selectedSeats.addAll(seats);
        selectedSeatsField.setText(formatSelectedSeats(selectedSeats));
        notifyInfo(
                "Asientos seleccionados",
                "Seleccionaste " + selectedSeats.size() + " asiento(s): "
                + formatSelectedSeats(selectedSeats) + ". Ahora puedes reservarlos."
        );
        updateButtonsState();
    }

    @FXML
    private void handleReserve(ActionEvent event) {
        if (!validateZoneSelected()) {
            notifyWarning("Zona requerida", "Debe seleccionar una zona para continuar.");
            return;
        }

        if (selectedSeats.isEmpty()) {
            notifyWarning("Asientos requeridos", "Debe seleccionar al menos un asiento antes de reservar.");
            return;
        }

        String currentUser = resolveCurrentUser();
        ReservationResult result;
        try {
            result = tcpClient.reserveSeats(currentUser, zoneComboBox.getValue(), selectedSeats);
        } catch (IllegalStateException ex) {
            notifyError("Servidor TCP", ex.getMessage());
            return;
        }

        if (!result.successful() || result.reservation() == null) {
            notifyOperationFailure("No se pudo completar la reserva", result.message());
            syncReservationStateForCurrentUser();
            return;
        }

        Reservation reservation = result.reservation();
        selectedSeats.clear();
        selectedSeats.addAll(reservation.getSeats());
        selectedSeatsField.setText(formatSelectedSeats(selectedSeats));
        currentReservationId = reservation.getReservationId();
        hasActiveReservation = true;
        purchaseCompleted = false;
        reservationStatusLabel.setText("Reserva activa - pendiente de compra");
        startReservationCountdown(reservation);
        notifyInfo(
                "Reserva creada",
                "La reserva " + reservation.getReservationId()
                + " fue creada para la zona " + reservation.getZoneName()
                + " con los asientos " + formatSelectedSeats(reservation.getSeats())
                + ". Confirma la compra antes de que expire."
        );
        updateButtonsState();
    }

    @FXML
    private void handleBuy(ActionEvent event) {
        if (currentReservationId == null || currentReservationId.isBlank()) {
            notifyWarning("Sin reserva", "No hay una reserva activa para comprar.");
            return;
        }

        Reservation reservation;
        try {
            reservation = tcpClient.getActiveReservation(resolveCurrentUser()).orElse(null);
        } catch (IllegalStateException ex) {
            notifyError("Servidor TCP", ex.getMessage());
            return;
        }

        if (reservation == null) {
            notifyWarning("Reserva no encontrada", "La reserva activa ya no está disponible.");
            syncReservationStateForCurrentUser();
            return;
        }

        boolean confirmed = mensaje.showConfirmation(
                "Confirmar compra",
                getStage(),
                "Se confirmará la compra de los asientos "
                + formatSelectedSeats(reservation.getSeats())
                + " en la zona " + reservation.getZoneName() + "."
        );
        if (!confirmed) {
            updateSystemMessage("La compra fue cancelada por el usuario.");
            return;
        }

        ReservationResult result;
        try {
            result = tcpClient.confirmPurchase(currentReservationId, resolveCurrentUser());
        } catch (IllegalStateException ex) {
            notifyError("Servidor TCP", ex.getMessage());
            return;
        }

        if (!result.successful()) {
            notifyOperationFailure("No se pudo confirmar la compra", result.message());
            syncReservationStateForCurrentUser();
            return;
        }

        Reservation purchasedReservation = result.reservation();
        purchaseCompleted = true;
        hasActiveReservation = false;
        currentReservationId = null;
        reservationStatusLabel.setText("Compra confirmada");
        stopReservationCountdown();
        clearSeatSelection();
        notifyInfo(
                "Compra exitosa",
                "La compra fue confirmada correctamente para los asientos "
                + (purchasedReservation == null ? "" : formatSelectedSeats(purchasedReservation.getSeats()))
                + "."
        );
        updateButtonsState();
    }

    @FXML
    private void handleCancelReservation(ActionEvent event) {
        if (currentReservationId == null || currentReservationId.isBlank()) {
            notifyWarning("Sin reserva", "No hay una reserva activa para cancelar.");
            return;
        }

        Reservation reservation;
        try {
            reservation = tcpClient.getActiveReservation(resolveCurrentUser()).orElse(null);
        } catch (IllegalStateException ex) {
            notifyError("Servidor TCP", ex.getMessage());
            return;
        }

        if (reservation == null) {
            notifyWarning("Reserva no encontrada", "La reserva activa ya no está disponible.");
            syncReservationStateForCurrentUser();
            return;
        }

        boolean confirmed = mensaje.showConfirmation(
                "Cancelar reserva",
                getStage(),
                "Se liberarán los asientos " + formatSelectedSeats(reservation.getSeats())
                + " de la zona " + reservation.getZoneName() + "."
        );
        if (!confirmed) {
            updateSystemMessage("La cancelación de la reserva fue anulada por el usuario.");
            return;
        }

        ReservationResult result;
        try {
            result = tcpClient.cancelReservation(currentReservationId, resolveCurrentUser());
        } catch (IllegalStateException ex) {
            notifyError("Servidor TCP", ex.getMessage());
            return;
        }

        if (!result.successful()) {
            notifyOperationFailure("No se pudo cancelar la reserva", result.message());
            syncReservationStateForCurrentUser();
            return;
        }

        hasActiveReservation = false;
        purchaseCompleted = false;
        currentReservationId = null;
        reservationStatusLabel.setText("Sin reserva activa");
        stopReservationCountdown();
        clearSeatSelection();
        notifyInfo("Reserva cancelada", "La reserva fue cancelada y los asientos volvieron a estar disponibles.");
        updateButtonsState();
    }

    @FXML
    private void handleBack(ActionEvent event) {
        stopReservationCountdown();
        FlowController.getInstance().goView("PrincipalView");
    }

    @Override
    public void initialize() {
        stopReservationCountdown();
        loadZones();
        configureInitialState();
        configureZoneListener();
        syncReservationStateForCurrentUser();
    }

    private void loadZones() {
        zoneComboBox.setItems(FXCollections.observableArrayList(
                "VIP",
                "Preferencial",
                "General"
        ));
    }

    private void configureInitialState() {
        userLabel.setText("Usuario: " + resolveCurrentUser());
        eventStatusLabel.setText("Evento: ACTIVO");
        selectedSeatsField.setText("");
        reservationStatusLabel.setText("Sin reserva activa");
        reservationCountdownLabel.setText("Tiempo restante: --:--");
        updateSystemMessage("Seleccione una zona y luego elija los asientos que desea reservar.");
        reserveButton.setDisable(true);
        buyButton.setDisable(true);
        cancelReservationButton.setDisable(true);
    }

    private void configureZoneListener() {
        zoneComboBox.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (restoringReservationState || syncingReservationState) {
                return;
            }

            if (hasActiveReservation && oldValue != null && newValue != null && !newValue.equalsIgnoreCase(oldValue)) {
                restoringReservationState = true;
                zoneComboBox.setValue(oldValue);
                restoringReservationState = false;
                notifyWarning("Cambio no permitido", "No puede cambiar la zona mientras exista una reserva activa.");
                return;
            }

            clearSeatSelection();

            if (newValue != null) {
                updateSystemMessage("Zona seleccionada: " + newValue + ". Ahora puede seleccionar sus asientos.");
            } else {
                updateSystemMessage("Seleccione una zona para continuar.");
            }

            updateButtonsState();
        });
    }

    private void syncReservationStateForCurrentUser() {
        String currentUser = resolveCurrentUser();
        syncingReservationState = true;
        try {
            tcpClient.getActiveReservation(currentUser).ifPresentOrElse(reservation -> {
                restoringReservationState = true;
                try {
                    zoneComboBox.setValue(reservation.getZoneName());
                } finally {
                    restoringReservationState = false;
                }

                selectedSeats.clear();
                selectedSeats.addAll(reservation.getSeats());
                selectedSeatsField.setText(formatSelectedSeats(selectedSeats));
                currentReservationId = reservation.getReservationId();
                hasActiveReservation = true;
                purchaseCompleted = false;
                reservationStatusLabel.setText("Reserva activa - pendiente de compra");
                startReservationCountdown(reservation);
                updateSystemMessage(
                        "Tiene una reserva activa en la zona " + reservation.getZoneName()
                        + " para los asientos " + formatSelectedSeats(reservation.getSeats()) + "."
                );
            }, () -> {
                hasActiveReservation = false;
                purchaseCompleted = false;
                currentReservationId = null;
                reservationStatusLabel.setText("Sin reserva activa");
                stopReservationCountdown();
                clearSeatSelection();
            });
        } catch (IllegalStateException ex) {
            hasActiveReservation = false;
            purchaseCompleted = false;
            currentReservationId = null;
            reservationStatusLabel.setText("Sin reserva activa");
            stopReservationCountdown();
            clearSeatSelection();
            notifyError("Servidor TCP", ex.getMessage());
        } finally {
            syncingReservationState = false;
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

    private String formatSelectedSeats(List<String> seats) {
        return seats.stream().collect(Collectors.joining(", "));
    }

    private void startReservationCountdown(Reservation reservation) {
        stopReservationCountdown();

        if (reservation == null) {
            reservationCountdownLabel.setText("Tiempo restante: --:--");
            return;
        }

        reservationExpirationTime = reservation.getExpiresInstant();
        updateCountdownLabel();

        reservationCountdownTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> updateCountdownLabel()));
        reservationCountdownTimeline.setCycleCount(Animation.INDEFINITE);
        reservationCountdownTimeline.play();
    }

    private void stopReservationCountdown() {
        if (reservationCountdownTimeline != null) {
            reservationCountdownTimeline.stop();
            reservationCountdownTimeline = null;
        }

        reservationExpirationTime = null;
        if (reservationCountdownLabel != null) {
            reservationCountdownLabel.setText("Tiempo restante: --:--");
        }
    }

    private void updateCountdownLabel() {
        if (reservationExpirationTime == null || currentReservationId == null || currentReservationId.isBlank()) {
            reservationCountdownLabel.setText("Tiempo restante: --:--");
            return;
        }

        long remainingSeconds = java.time.Duration.between(Instant.now(), reservationExpirationTime).toSeconds();
        if (remainingSeconds <= 0) {
            reservationCountdownLabel.setText("Tiempo restante: 00:00");
            stopReservationCountdown();
            updateSystemMessage("La reserva expiró. Los asientos fueron liberados automáticamente.");
            syncReservationStateForCurrentUser();
            return;
        }

        long minutes = remainingSeconds / 60;
        long seconds = remainingSeconds % 60;
        reservationCountdownLabel.setText(String.format("Tiempo restante: %02d:%02d", minutes, seconds));
    }

    private void updateSystemMessage(String message) {
        systemMessageLabel.setText(message);
    }

    private void notifyInfo(String title, String message) {
        updateSystemMessage(message);
        mensaje.showModal(Alert.AlertType.INFORMATION, title, getStage(), message);
    }

    private void notifyWarning(String title, String message) {
        updateSystemMessage(message);
        mensaje.showModal(Alert.AlertType.WARNING, title, getStage(), message);
    }

    private void notifyError(String title, String message) {
        updateSystemMessage(message);
        mensaje.showModal(Alert.AlertType.ERROR, title, getStage(), message);
    }

    private void notifyOperationFailure(String title, String message) {
        if (message == null || message.isBlank()) {
            notifyError(title, "La operación no pudo completarse.");
            return;
        }

        String normalizedMessage = message.toLowerCase();
        if (normalizedMessage.contains("no fue posible")
                || normalizedMessage.contains("no existe")
                || normalizedMessage.contains("error")) {
            notifyError(title, message);
            return;
        }

        notifyWarning(title, message);
    }

    private void updateButtonsState() {
        boolean hasZone = validateZoneSelected();
        boolean hasSeats = !selectedSeats.isEmpty();

        if (purchaseCompleted) {
            reserveButton.setDisable(true);
            buyButton.setDisable(true);
            cancelReservationButton.setDisable(true);
            return;
        }

        if (hasActiveReservation) {
            reserveButton.setDisable(true);
            buyButton.setDisable(false);
            cancelReservationButton.setDisable(false);
            return;
        }

        reserveButton.setDisable(!(hasZone && hasSeats));
        buyButton.setDisable(true);
        cancelReservationButton.setDisable(true);
    }

    private String resolveCurrentUser() {
        Object currentUser = AppContext.getInstance().get("currentUser");
        if (currentUser instanceof String) {
            String user = (String) currentUser;
            if (!user.isBlank()) {
                return user;
            }
        }
        return "Massiel";
    }
}
