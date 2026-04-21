package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.control.Tooltip;

public class SeatSelectionController extends Controller implements Initializable {

    private static final String DEFAULT_SELECTION_MESSAGE = "Seleccione uno o varios asientos disponibles.";
    private static final int COMPACT_LAYOUT_THRESHOLD = 160;

    @FXML
    private Label zoneLabel;
    @FXML
    private Label selectedCountLabel;
    @FXML
    private Label selectionMessageLabel;
    @FXML
    private GridPane seatGrid;
    @FXML
    private Button confirmButton;
    @FXML
    private Button closeButton;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final List<String> selectedSeats = new ArrayList<>();

    private String zone;
    private boolean compactLayout;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public void initialize() {
        zone = getAction();
        if (zone == null || zone.isBlank()) {
            zone = "VIP";
        }

        zoneLabel.setText("Zona: " + zone);
        selectionMessageLabel.setText(DEFAULT_SELECTION_MESSAGE);
        generateSeats();
    }

    @FXML
    private void handleConfirm(ActionEvent event) {
        getStage().close();
    }

    @FXML
    private void handleClose(ActionEvent event) {
        selectedSeats.clear();
        updateSelectedCount();
        getStage().close();
    }

    public List<String> getSelectedSeats() {
        return new ArrayList<>(selectedSeats);
    }

    private void generateSeats() {
        seatGrid.getChildren().clear();
        selectedSeats.clear();

        Zone currentZone;
        try {
            currentZone = tcpClient.getZone(zone).orElse(null);
        } catch (IllegalStateException ex) {
            currentZone = null;
        }

        if (currentZone == null || currentZone.getSeatMatrix() == null) {
            updateSelectedCount();
            confirmButton.setDisable(true);
            return;
        }

        Seat[][] matrix = currentZone.getSeatMatrix();
        compactLayout = shouldUseCompactLayout(matrix);
        configureSeatGridLayout();

        if (compactLayout) {
            addCompactHeaders(matrix);
        }

        for (int row = 0; row < matrix.length; row++) {
            for (int column = 0; column < matrix[row].length; column++) {
                Seat seat = matrix[row][column];
                if (seat == null) {
                    continue;
                }

                String seatId = seat.getSeatId();
                Button seatButton = new Button(compactLayout ? "" : seatId);
                seatButton.setPrefWidth(compactLayout ? 34 : 54);
                seatButton.setPrefHeight(compactLayout ? 30 : 36);
                seatButton.setMinWidth(compactLayout ? 34 : 54);
                seatButton.setMinHeight(compactLayout ? 30 : 36);
                seatButton.setMaxWidth(compactLayout ? 34 : 54);
                seatButton.setMaxHeight(compactLayout ? 30 : 36);
                seatButton.setTooltip(new Tooltip(buildSeatTooltip(seat)));
                seatButton.setOnMouseEntered(event -> selectionMessageLabel.setText(buildSeatTooltip(seat)));
                seatButton.setOnMouseExited(event -> restoreSelectionMessage());

                if (seat.getStatus() == SeatStatus.AVAILABLE) {
                    seatButton.setStyle(getAvailableSeatStyle());
                    seatButton.setOnAction(actionEvent -> toggleSeatSelection(seatButton, seatId));
                } else if (seat.getStatus() == SeatStatus.RESERVED) {
                    seatButton.setStyle(getReservedSeatStyle());
                    seatButton.setDisable(true);
                } else {
                    seatButton.setStyle(getSoldSeatStyle());
                    seatButton.setDisable(true);
                }

                int gridColumn = compactLayout ? column + 1 : column;
                int gridRow = compactLayout ? row + 1 : row;
                seatGrid.add(seatButton, gridColumn, gridRow);
            }
        }

        updateSelectedCount();
        restoreSelectionMessage();
        confirmButton.setDisable(true);
    }

    private void toggleSeatSelection(Button seatButton, String seatId) {
        if (selectedSeats.contains(seatId)) {
            selectedSeats.remove(seatId);
            seatButton.setStyle(getAvailableSeatStyle());
            selectionMessageLabel.setText("Asiento " + seatId + " removido de la seleccion.");
        } else {
            selectedSeats.add(seatId);
            seatButton.setStyle(getSelectedSeatStyle());
            selectionMessageLabel.setText("Asiento " + seatId + " agregado a la seleccion.");
        }

        updateSelectedCount();
    }

    private void updateSelectedCount() {
        selectedCountLabel.setText("Seleccionados: " + selectedSeats.size());
        confirmButton.setDisable(selectedSeats.isEmpty());
    }

    private boolean shouldUseCompactLayout(Seat[][] matrix) {
        if (matrix == null || matrix.length == 0 || matrix[0] == null) {
            return false;
        }
        return matrix.length * matrix[0].length >= COMPACT_LAYOUT_THRESHOLD;
    }

    private void configureSeatGridLayout() {
        seatGrid.setHgap(compactLayout ? 8 : 10);
        seatGrid.setVgap(compactLayout ? 8 : 10);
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

    private String buildSeatTooltip(Seat seat) {
        return "Asiento " + seat.getSeatId() + " - " + translateSeatStatus(seat.getStatus());
    }

    private String translateSeatStatus(SeatStatus status) {
        return switch (status) {
            case AVAILABLE -> "Disponible";
            case RESERVED -> "Reservado";
            case SOLD -> "Vendido";
        };
    }

    private void restoreSelectionMessage() {
        if (selectedSeats.isEmpty()) {
            selectionMessageLabel.setText(compactLayout
                    ? "Vista compacta activada para esta zona. Usa las guias laterales y pasa el mouse sobre un asiento para ver su codigo."
                    : DEFAULT_SELECTION_MESSAGE);
            return;
        }

        selectionMessageLabel.setText("Asientos seleccionados: " + String.join(", ", selectedSeats));
    }

    private String getAvailableSeatStyle() {
        return "-fx-background-color: #d9efce;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-size: 11px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #bad9aa;"
                + "-fx-border-width: 1;"
                + "-fx-padding: 2 4 2 4;"
                + "-fx-cursor: hand;";
    }

    private String getSelectedSeatStyle() {
        return "-fx-background-color: #f6dfb8;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-size: 11px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #e5ca97;"
                + "-fx-border-width: 1;"
                + "-fx-padding: 2 4 2 4;"
                + "-fx-cursor: hand;";
    }

    private String getReservedSeatStyle() {
        return "-fx-background-color: #efc9c4;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-size: 11px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #ddb0ac;"
                + "-fx-border-width: 1;"
                + "-fx-padding: 2 4 2 4;";
    }

    private String getSoldSeatStyle() {
        return "-fx-background-color: #d7d2dc;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-size: 11px;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #c3bbc9;"
                + "-fx-border-width: 1;"
                + "-fx-padding: 2 4 2 4;";
    }
}
