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

public class SeatSelectionController extends Controller implements Initializable {

    @FXML
    private Label zoneLabel;
    @FXML
    private Label selectedCountLabel;
    @FXML
    private GridPane seatGrid;
    @FXML
    private Button confirmButton;
    @FXML
    private Button closeButton;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final List<String> selectedSeats = new ArrayList<>();

    private String zone;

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

        for (int row = 0; row < matrix.length; row++) {
            for (int column = 0; column < matrix[row].length; column++) {
                Seat seat = matrix[row][column];
                if (seat == null) {
                    continue;
                }

                String seatId = seat.getSeatId();
                Button seatButton = new Button(seatId);
                seatButton.setPrefWidth(45);
                seatButton.setPrefHeight(35);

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

                seatGrid.add(seatButton, column, row);
            }
        }

        updateSelectedCount();
        confirmButton.setDisable(true);
    }

    private void toggleSeatSelection(Button seatButton, String seatId) {
        if (selectedSeats.contains(seatId)) {
            selectedSeats.remove(seatId);
            seatButton.setStyle(getAvailableSeatStyle());
        } else {
            selectedSeats.add(seatId);
            seatButton.setStyle(getSelectedSeatStyle());
        }

        updateSelectedCount();
    }

    private void updateSelectedCount() {
        selectedCountLabel.setText("Seleccionados: " + selectedSeats.size());
        confirmButton.setDisable(selectedSeats.isEmpty());
    }

    private String getAvailableSeatStyle() {
        return "-fx-background-color: #d9efce;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #bad9aa;"
                + "-fx-border-width: 1;"
                + "-fx-cursor: hand;";
    }

    private String getSelectedSeatStyle() {
        return "-fx-background-color: #f6dfb8;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #e5ca97;"
                + "-fx-border-width: 1;"
                + "-fx-cursor: hand;";
    }

    private String getReservedSeatStyle() {
        return "-fx-background-color: #efc9c4;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #ddb0ac;"
                + "-fx-border-width: 1;";
    }

    private String getSoldSeatStyle() {
        return "-fx-background-color: #d7d2dc;"
                + "-fx-text-fill: #5d4b6d;"
                + "-fx-font-weight: bold;"
                + "-fx-background-radius: 10;"
                + "-fx-border-radius: 10;"
                + "-fx-border-color: #c3bbc9;"
                + "-fx-border-width: 1;";
    }
}
