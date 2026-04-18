package cr.ac.una.concurrentconcertbookingsystem.controller;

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
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.service.ZoneFileService;
import cr.ac.una.concurrentconcertbookingsystem.util.Mensaje;
import javafx.scene.control.Alert;

/**
 * FXML Controller class
 *
 * @author Massi
 */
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
    
    private final ZoneFileService zoneFileService = new ZoneFileService();
    private final Mensaje mensaje = new Mensaje();
    
    private final List<String> selectedSeats = new ArrayList<>();

    private int rows;
    private int cols;
    private String zone;

    /**
     * Initializes the controller class.
     */
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // TODO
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
    
    private void configureZone(String zone) {
        switch (zone) {
            case "VIP":
                rows = 5;
                cols = 10;
                break;
            case "Preferencial":
                rows = 10;
                cols = 15;
                break;
            case "General":
                rows = 20;
                cols = 20;
                break;
            default:
                rows = 5;
                cols = 5;
        }
    }

    private void generateSeats() {
    seatGrid.getChildren().clear();
    selectedSeats.clear();
    updateSelectedCount();
    updateSelectionMessage("Seleccione uno o varios asientos disponibles.");

    Zone currentZone = zoneFileService.getZones().stream()
            .filter(z -> z.getName().equalsIgnoreCase(zone))
            .findFirst()
            .orElse(null);

    if (currentZone == null) {
        updateSelectionMessage("No fue posible cargar la zona seleccionada.");
        return;
    }

    Seat[][] matrix = currentZone.getSeatMatrix();

    for (int i = 0; i < matrix.length; i++) {
        for (int j = 0; j < matrix[i].length; j++) {
            Seat seat = matrix[i][j];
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

            seatGrid.add(seatButton, j, i);
        }
    }
}
    private void handleSeatClick(Button button, String seatId) {

        if (selectedSeats.contains(seatId)) {
            selectedSeats.remove(seatId);
            button.getStyleClass().remove("seat-selected");
            button.getStyleClass().add("seat-available");
        } else {
            selectedSeats.add(seatId);
            button.getStyleClass().remove("seat-available");
            button.getStyleClass().add("seat-selected");
        }

        updateSelectedCount();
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

    configureZone(this.zone);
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
