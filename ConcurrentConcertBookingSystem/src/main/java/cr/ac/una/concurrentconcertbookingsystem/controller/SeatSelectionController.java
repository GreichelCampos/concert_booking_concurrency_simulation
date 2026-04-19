package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.util.Mensaje;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;

public class SeatSelectionController extends Controller implements Initializable {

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
    private final Mensaje mensaje = new Mensaje();
    private final List<String> selectedSeats = new ArrayList<>();

    private String zone;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // Required by JavaFX.
    }

    @FXML
    private void handleConfirm(ActionEvent event) {
        if (selectedSeats.isEmpty()) {
            updateSelectionMessage("Seleccione al menos un asiento antes de continuar.");
            mensaje.showModal(
                    Alert.AlertType.WARNING,
                    "Selección incompleta",
                    getStage(),
                    "Debe seleccionar al menos un asiento antes de confirmar."
            );
            return;
        }

        updateSelectionMessage("Selección confirmada: " + String.join(", ", selectedSeats) + ".");
        getStage().close();
    }

    @FXML
    private void handleClose(ActionEvent event) {
        selectedSeats.clear();
        getStage().close();
    }

    private void generateSeats() {
        seatGrid.getChildren().clear();
        selectedSeats.clear();
        updateSelectedCount();
        updateSelectionMessage("Seleccione uno o varios asientos disponibles.");

        Zone currentZone;
        try {
            currentZone = tcpClient.getZone(zone).orElse(null);
        } catch (IllegalStateException ex) {
            updateSelectionMessage("No fue posible consultar la zona en el servidor TCP.");
            mensaje.showModal(Alert.AlertType.ERROR, "Zona", getStage(), ex.getMessage());
            return;
        }

        if (currentZone == null) {
            updateSelectionMessage("No fue posible cargar la zona seleccionada.");
            return;
        }

        Seat[][] matrix = currentZone.getSeatMatrix();

        for (int row = 0; row < matrix.length; row++) {
            for (int column = 0; column < matrix[row].length; column++) {
                Seat seat = matrix[row][column];
                String seatId = String.valueOf((char) ('A' + seat.getRow())) + (seat.getColumn() + 1);

                Button seatButton = new Button(seatId);
                seatButton.setPrefWidth(45);
                seatButton.setPrefHeight(35);

                if (seat.getStatus() == SeatStatus.AVAILABLE) {
                    seatButton.setStyle(getAvailableSeatStyle());
                    seatButton.setOnAction(e -> toggleSeatSelection(seatButton, seatId));
                } else if (seat.getStatus() == SeatStatus.RESERVED) {
                    seatButton.setStyle(getReservedSeatStyle());
                    seatButton.setDisable(true);
                } else if (seat.getStatus() == SeatStatus.SOLD) {
                    seatButton.setStyle(getSoldSeatStyle());
                    seatButton.setDisable(true);
                }

                seatGrid.add(seatButton, column, row);
            }
        }
    }

    private void updateSelectedCount() {
        selectedCountLabel.setText("Seleccionados: " + selectedSeats.size());
    }

    private void updateSelectionMessage(String message) {
        if (selectionMessageLabel != null) {
            selectionMessageLabel.setText(message);
        }
    }

    public List<String> getSelectedSeats() {
        return new ArrayList<>(selectedSeats);
    }

    @Override
    public void initialize() {
        this.zone = getAction();

        if (this.zone == null || this.zone.isBlank()) {
            this.zone = "VIP";
        }

        zoneLabel.setText("Zona: " + this.zone);
        generateSeats();
    }

    private String getAvailableSeatStyle() {
        return "-fx-background-color: #b7dca8;"
                + "-fx-text-fill: #1f2a44;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-cursor: hand;";
    }

    private String getSelectedSeatStyle() {
        return "-fx-background-color: #ead7a0;"
                + "-fx-text-fill: #1f2a44;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-cursor: hand;";
    }

    private String getReservedSeatStyle() {
        return "-fx-background-color: #e9beb9;"
                + "-fx-text-fill: #1f2a44;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;";
    }

    private String getSoldSeatStyle() {
        return "-fx-background-color: #c9c9c9;"
                + "-fx-text-fill: #1f2a44;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;";
    }

    private void toggleSeatSelection(Button seatButton, String seatId) {
        if (selectedSeats.contains(seatId)) {
            selectedSeats.remove(seatId);
            seatButton.setStyle(getAvailableSeatStyle());
            updateSelectionMessage("Se removió el asiento " + seatId + " de la selección.");
        } else {
            selectedSeats.add(seatId);
            seatButton.setStyle(getSelectedSeatStyle());
            updateSelectionMessage("Asientos listos para confirmar: " + String.join(", ", selectedSeats) + ".");
        }

        selectedCountLabel.setText("Seleccionados: " + selectedSeats.size());
    }
}
