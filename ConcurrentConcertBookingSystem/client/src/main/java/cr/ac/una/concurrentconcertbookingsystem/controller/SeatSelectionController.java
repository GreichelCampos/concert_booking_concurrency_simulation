package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationResult;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

/**
 * Controlador del modal de seleccion de asientos.
 * Ahora consulta el servidor en cada clic, permite mezclar zonas y mantiene
 * sincronizacion visual mediante polling periodico.
 */
public class SeatSelectionController extends Controller implements Initializable {

    private static final String DEFAULT_SELECTION_MESSAGE = "Elija una zona y haga clic sobre los asientos.";
    private static final double POLLING_INTERVAL_SECONDS = 0.75;

    @FXML
    private Label zoneLabel;
    @FXML
    private Label selectedCountLabel;
    @FXML
    private Label selectionMessageLabel;
    @FXML
    private GridPane seatGrid;
    @FXML
    private Button closeButton;
    @FXML
    private HBox zoneSelectorContainer;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final List<Zone> zonesSnapshot = new ArrayList<>();

    private Reservation activeReservation;
    private String currentUsername;
    private String selectedZoneName;
    private Timeline pollingTimeline;
    private boolean pollingRefreshInFlight;
    private boolean toggleInProgress;
    private boolean compactLayout;
    private String lastZoneSelectorSignature = "";
    private String lastRenderedZoneSignature = "";

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public String getViewName() {
        return "SeatSelectionView";
    }

    @Override
    public void initialize() {
        stopPolling();
        zonesSnapshot.clear();
        activeReservation = null;
        currentUsername = currentUser();
        selectedZoneName = getAction();
        selectedCountLabel.setText("Seleccionados: 0");
        selectionMessageLabel.setText(DEFAULT_SELECTION_MESSAGE);

        if (currentUsername == null) {
            zoneLabel.setText("No hay un usuario activo.");
            seatGrid.getChildren().clear();
            return;
        }

        refreshFromServer(false);
    }

    @FXML
    private void handleClose(ActionEvent event) {
        stopPolling();
        getStage().close();
    }

    public List<String> getSelectedSeats() {
        return activeReservation == null ? List.of() : activeReservation.getSeats();
    }

    private void refreshFromServer(boolean backgroundRefresh) {
        if (currentUsername == null || pollingRefreshInFlight || toggleInProgress) {
            return;
        }

        pollingRefreshInFlight = true;

        if (!backgroundRefresh) {
            selectionMessageLabel.setText("Actualizando estado desde el servidor...");
        }

        CompletableFuture
                .supplyAsync(this::fetchSelectionState)
                .whenComplete((state, throwable) -> Platform.runLater(() -> {
                    pollingRefreshInFlight = false;

                    if (throwable != null || state == null) {
                        if (!backgroundRefresh) {
                            selectionMessageLabel.setText("No fue posible consultar el estado del servidor.");
                        }
                        updateZoneSelectorState();
                        return;
                    }

                    applyState(state);
                    startPolling();
                }));
    }

    private SelectionState fetchSelectionState() {
        List<Zone> zones = tcpClient.getZones();
        Optional<Reservation> reservation = tcpClient.getActiveReservation(currentUsername);
        return new SelectionState(zones, reservation.orElse(null));
    }

    private void applyState(SelectionState state) {
        zonesSnapshot.clear();
        zonesSnapshot.addAll(state.zones());
        activeReservation = state.activeReservation();

        if (!isKnownZone(selectedZoneName)) {
            selectedZoneName = resolvePreferredZone();
        }

        String zoneSelectorSignature = buildZoneSelectorSignature();
        if (!zoneSelectorSignature.equals(lastZoneSelectorSignature)) {
            rebuildZoneSelector();
            lastZoneSelectorSignature = zoneSelectorSignature;
        }

        String currentZoneSignature = buildCurrentZoneSignature();
        if (!currentZoneSignature.equals(lastRenderedZoneSignature)) {
            renderCurrentZone();
            lastRenderedZoneSignature = currentZoneSignature;
        }

        updateSelectedCount();
        restoreSelectionMessage();
        updateZoneSelectorState();
    }

    private void rebuildZoneSelector() {
        zoneSelectorContainer.getChildren().clear();

        for (Zone zone : zonesSnapshot) {
            Button zoneButton = new Button(buildZoneButtonText(zone));
            zoneButton.setWrapText(true);
            zoneButton.setPrefWidth(210);
            zoneButton.setPrefHeight(82);
            zoneButton.setStyle(buildZoneButtonStyle(zone.getName().equalsIgnoreCase(selectedZoneName),
                    activeReservation != null && !activeReservation.getSeatsForZone(zone.getName()).isEmpty()));
            zoneButton.setOnAction(event -> {
                selectedZoneName = zone.getName();
                lastZoneSelectorSignature = "";
                lastRenderedZoneSignature = "";
                rebuildZoneSelector();
                renderCurrentZone();
                restoreSelectionMessage();
            });
            zoneSelectorContainer.getChildren().add(zoneButton);
        }
    }

    private void renderCurrentZone() {
        seatGrid.getChildren().clear();

        Zone currentZone = resolveZoneSnapshot(selectedZoneName);
        if (currentZone == null || currentZone.getSeatMatrix() == null) {
            zoneLabel.setText("No se pudo cargar la zona seleccionada.");
            return;
        }

        zoneLabel.setText("Zona activa: " + currentZone.getName());
        Seat[][] matrix = currentZone.getSeatMatrix();
        compactLayout = true;
        seatGrid.setHgap(10);
        seatGrid.setVgap(10);
        addCompactHeaders(matrix);

        for (int row = 0; row < matrix.length; row++) {
            for (int column = 0; column < matrix[row].length; column++) {
                Seat seat = matrix[row][column];
                if (seat == null) {
                    continue;
                }

                boolean selectedByMe = activeReservation != null
                        && activeReservation.hasSeat(currentZone.getName(), seat.getSeatId());
                Button seatButton = createSeatButton(currentZone.getName(), seat, selectedByMe);
                seatGrid.add(seatButton, column + 1, row + 1);
            }
        }
    }

    private Button createSeatButton(String zoneName, Seat seat, boolean selectedByMe) {
        boolean soldToMe = seat.getStatus() == SeatStatus.SOLD && currentUsername != null
                && currentUsername.equals(seat.getReservedBy());
        Button seatButton = new Button(resolveSeatButtonText(seat, selectedByMe, soldToMe));
        seatButton.setPrefWidth(42);
        seatButton.setPrefHeight(36);
        seatButton.setMinWidth(42);
        seatButton.setMinHeight(36);
        seatButton.setMaxWidth(42);
        seatButton.setMaxHeight(36);

        String tooltipText = buildSeatTooltip(seat, selectedByMe, soldToMe);
        seatButton.setTooltip(new Tooltip(tooltipText));
        seatButton.setOnMouseEntered(event -> selectionMessageLabel.setText(tooltipText));
        seatButton.setOnMouseExited(event -> restoreSelectionMessage());

        if (toggleInProgress || pollingRefreshInFlight) {
            seatButton.setDisable(true);
        }

        if (selectedByMe) {
            seatButton.setStyle(getSelectedByMeSeatStyle());
            seatButton.setOnAction(event -> toggleSeat(zoneName, seat.getSeatId()));
            return seatButton;
        }

        if (soldToMe) {
            seatButton.setStyle(getSoldByMeSeatStyle());
            seatButton.setDisable(true);
            return seatButton;
        }

        if (seat.getStatus() == SeatStatus.AVAILABLE) {
            seatButton.setStyle(getAvailableSeatStyle());
            seatButton.setOnAction(event -> toggleSeat(zoneName, seat.getSeatId()));
            return seatButton;
        }

        if (seat.getStatus() == SeatStatus.RESERVED) {
            seatButton.setStyle(getReservedByOtherSeatStyle());
            seatButton.setDisable(true);
            return seatButton;
        }

        seatButton.setStyle(getSoldSeatStyle());
        seatButton.setDisable(true);
        return seatButton;
    }

    private void toggleSeat(String zoneName, String seatId) {
        if (currentUsername == null || toggleInProgress) {
            return;
        }

        toggleInProgress = true;
        selectionMessageLabel.setText("Procesando " + zoneName + " - " + seatId + "...");
        updateZoneSelectorState();

        CompletableFuture
                .supplyAsync(() -> tcpClient.toggleSeat(currentUsername, zoneName, seatId))
                .whenComplete((result, throwable) -> Platform.runLater(() -> {
                    toggleInProgress = false;

                    if (throwable != null) {
                        selectionMessageLabel.setText("No fue posible actualizar el asiento " + seatId + ".");
                        refreshFromServer(false);
                        return;
                    }

                    handleToggleResult(result);
                }));
    }

    private void handleToggleResult(ReservationResult result) {
        if (result == null) {
            selectionMessageLabel.setText("No se recibio una respuesta valida del servidor.");
            refreshFromServer(false);
            return;
        }

        selectionMessageLabel.setText(result.message());
        refreshFromServer(true);
    }

    private void updateSelectedCount() {
        int selectedSeats = activeReservation == null ? 0 : activeReservation.getTotalSeatCount();
        selectedCountLabel.setText("Reservados: " + selectedSeats);
    }

    private void updateZoneSelectorState() {
        boolean disableActions = currentUsername == null || pollingRefreshInFlight || toggleInProgress;
        closeButton.setDisable(toggleInProgress);
        seatGrid.setDisable(disableActions);

        for (javafx.scene.Node node : zoneSelectorContainer.getChildren()) {
            node.setDisable(disableActions);
        }
    }

    private void addCompactHeaders(Seat[][] matrix) {
        for (int column = 0; column < matrix[0].length; column++) {
            Label columnLabel = new Label(String.valueOf(column + 1));
            columnLabel.getStyleClass().add("seat-axis-label");
            seatGrid.add(columnLabel, column + 1, 0);
        }

        for (int row = 0; row < matrix.length; row++) {
            Label rowLabel = new Label(String.valueOf((char) ('A' + row)));
            rowLabel.getStyleClass().add("seat-axis-label");
            seatGrid.add(rowLabel, 0, row + 1);
        }
    }

    private String resolvePreferredZone() {
        if (activeReservation != null && !activeReservation.getSeatsByZone().isEmpty()) {
            return activeReservation.getSeatsByZone().keySet().iterator().next();
        }

        return zonesSnapshot.isEmpty() ? null : zonesSnapshot.get(0).getName();
    }

    private Zone resolveZoneSnapshot(String zoneName) {
        return zonesSnapshot.stream()
                .filter(zone -> zone.getName().equalsIgnoreCase(zoneName == null ? "" : zoneName))
                .findFirst()
                .orElse(null);
    }

    private boolean isKnownZone(String zoneName) {
        return resolveZoneSnapshot(zoneName) != null;
    }

    private String buildZoneButtonText(Zone zone) {
        int selectedInZone = activeReservation == null ? 0 : activeReservation.getSeatsForZone(zone.getName()).size();
        return zone.getName()
                + "\nDisponibles: " + zone.getAvailableSeats()
                + " | Reservados: " + selectedInZone;
    }

    private String buildZoneButtonStyle(boolean selectedZone, boolean containsMySeats) {
        if (selectedZone) {
            return "-fx-background-color: #f7d9aa;"
                    + "-fx-text-fill: #4d3723;"
                    + "-fx-font-size: 12px;"
                    + "-fx-font-weight: bold;"
                    + "-fx-background-radius: 18;"
                    + "-fx-border-radius: 18;"
                    + "-fx-border-color: #db9a49;"
                    + "-fx-border-width: 2;"
                    + "-fx-padding: 10 14 10 14;";
        }

        if (containsMySeats) {
            return "-fx-background-color: #e8efff;"
                    + "-fx-text-fill: #38507f;"
                    + "-fx-font-size: 12px;"
                    + "-fx-font-weight: bold;"
                    + "-fx-background-radius: 18;"
                    + "-fx-border-radius: 18;"
                    + "-fx-border-color: #7da3ef;"
                    + "-fx-border-width: 1.5;"
                    + "-fx-padding: 10 14 10 14;";
        }

        return "-fx-background-color: #f6f2ec;"
                + "-fx-text-fill: #625045;"
                + "-fx-font-size: 12px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 18;"
                + "-fx-border-radius: 18;"
                + "-fx-border-color: #d7c7bb;"
                + "-fx-border-width: 1;"
                + "-fx-padding: 10 14 10 14;";
    }

    private String buildSeatTooltip(Seat seat, boolean selectedByMe, boolean soldToMe) {
        return "Asiento " + seat.getSeatId() + " - " + translateSeatStatus(seat.getStatus(), selectedByMe, soldToMe);
    }

    private String translateSeatStatus(SeatStatus status, boolean selectedByMe, boolean soldToMe) {
        if (selectedByMe) {
            return "Reservado por mi";
        }

        if (soldToMe) {
            return "Comprado por mi";
        }

        return switch (status) {
            case AVAILABLE -> "Disponible";
            case RESERVED -> "Reservado por otro cliente";
            case SOLD -> "Vendido a otro cliente";
        };
    }

    private String resolveSeatButtonText(Seat seat, boolean selectedByMe, boolean soldToMe) {
        if (!compactLayout) {
            return seat.getSeatId();
        }

        if (selectedByMe) {
            return "MIO";
        }

        if (soldToMe) {
            return "COM";
        }

        return switch (seat.getStatus()) {
            case AVAILABLE -> "";
            case RESERVED -> "OTR";
            case SOLD -> "VEN";
        };
    }

    private void restoreSelectionMessage() {
        if (activeReservation == null || activeReservation.getSeatsByZone().isEmpty()) {
            selectionMessageLabel.setText(DEFAULT_SELECTION_MESSAGE);
            return;
        }

        selectionMessageLabel.setText("Seleccion actual: " + formatReservationSummary(activeReservation.getSeatsByZone()));
    }

    private String formatReservationSummary(Map<String, List<String>> seatsByZone) {
        List<String> zones = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : seatsByZone.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            zones.add(entry.getKey() + ": " + String.join(", ", entry.getValue()));
        }
        return String.join(" | ", zones);
    }

    private void startPolling() {
        if (pollingTimeline != null) {
            return;
        }

        pollingTimeline = new Timeline(
                new KeyFrame(Duration.seconds(POLLING_INTERVAL_SECONDS), event -> refreshFromServer(true))
        );
        pollingTimeline.setCycleCount(Timeline.INDEFINITE);
        pollingTimeline.play();
    }

    private void stopPolling() {
        if (pollingTimeline != null) {
            pollingTimeline.stop();
            pollingTimeline = null;
        }
        pollingRefreshInFlight = false;
        toggleInProgress = false;
        lastZoneSelectorSignature = "";
        lastRenderedZoneSignature = "";
    }

    private String currentUser() {
        Object currentUser = AppContext.getInstance().get("currentUser");
        if (currentUser instanceof String username && !username.isBlank()) {
            return username;
        }
        return null;
    }

    private String getAvailableSeatStyle() {
        return "-fx-background-color: #d9efce;"
                + "-fx-text-fill: #4c613e;"
                + "-fx-font-size: 10px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #9dca87;"
                + "-fx-border-width: 1;"
                + "-fx-padding: 2 4 2 4;"
                + "-fx-cursor: hand;";
    }

    private String getSelectedByMeSeatStyle() {
        return "-fx-background-color: #c6dafc;"
                + "-fx-text-fill: #294a81;"
                + "-fx-font-size: 9px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #668fd6;"
                + "-fx-border-width: 2.5;"
                + "-fx-padding: 2 4 2 4;"
                + "-fx-effect: dropshadow(gaussian, rgba(102, 143, 214, 0.18), 8, 0.12, 0, 1);"
                + "-fx-cursor: hand;";
    }

    private String getReservedByOtherSeatStyle() {
        return "-fx-background-color: #f8e79a;"
                + "-fx-text-fill: #6d5811;"
                + "-fx-font-size: 9px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #d4b23c;"
                + "-fx-border-style: segments(4, 4);"
                + "-fx-border-width: 1.5;"
                + "-fx-padding: 2 4 2 4;";
    }

    private String getSoldSeatStyle() {
        return "-fx-background-color: #bcaec8;"
                + "-fx-text-fill: #4f3f60;"
                + "-fx-font-size: 9px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #8c7aa0;"
                + "-fx-border-width: 1.5;"
                + "-fx-padding: 2 4 2 4;";
    }

    private String getSoldByMeSeatStyle() {
        return "-fx-background-color: linear-gradient(to bottom, #e2d4fb, #d2bef6);"
                + "-fx-text-fill: #5c3d85;"
                + "-fx-font-size: 9px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #9a74d0;"
                + "-fx-border-width: 2.5;"
                + "-fx-padding: 2 4 2 4;"
                + "-fx-effect: dropshadow(gaussian, rgba(154, 116, 208, 0.22), 8, 0.12, 0, 1);"
                + "-fx-opacity: 1;";
    }

    private String buildZoneSelectorSignature() {
        StringBuilder builder = new StringBuilder();
        builder.append(selectedZoneName == null ? "" : selectedZoneName).append('|');

        for (Zone zone : zonesSnapshot) {
            int selectedInZone = activeReservation == null ? 0 : activeReservation.getSeatsForZone(zone.getName()).size();
            builder.append(zone.getName())
                    .append(':')
                    .append(zone.getAvailableSeats())
                    .append(':')
                    .append(selectedInZone)
                    .append(';');
        }
        return builder.toString();
    }

    private String buildCurrentZoneSignature() {
        Zone currentZone = resolveZoneSnapshot(selectedZoneName);
        if (currentZone == null || currentZone.getSeatMatrix() == null) {
            return "NO_ZONE";
        }

        StringBuilder builder = new StringBuilder(currentZone.getName()).append('|');
        List<String> selectedSeats = activeReservation == null
                ? List.of()
                : activeReservation.getSeatsForZone(currentZone.getName());
        builder.append(String.join(",", selectedSeats)).append('|');

        for (Seat[] row : currentZone.getSeatMatrix()) {
            if (row == null) {
                continue;
            }
            for (Seat seat : row) {
                if (seat == null) {
                    continue;
                }
                builder.append(seat.getSeatId())
                        .append(':')
                        .append(seat.getStatus())
                        .append(':')
                        .append(seat.getReservationId() == null ? "-" : seat.getReservationId())
                        .append(';');
            }
        }
        return builder.toString();
    }

    private record SelectionState(List<Zone> zones, Reservation activeReservation) {
    }
}
