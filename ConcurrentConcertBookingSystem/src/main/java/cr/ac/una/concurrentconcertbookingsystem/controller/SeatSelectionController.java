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
    private GridPane seatGrid;
    @FXML
    private Button confirmButton;
    @FXML
    private Button closeButton;
    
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
           getStage().close();
    }

    @FXML
    private void handleClose(ActionEvent event) {
        selectedSeats.clear();
        getStage().close();
    }

    
    public void setData(String zone) {
        this.zone = zone;
        zoneLabel.setText("Zona: " + zone);

        configureZone(zone);
        generateSeats();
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

        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {

                String seatId = String.valueOf((char) ('A' + i)) + (j + 1);

                Button seatButton = new Button(seatId);
                seatButton.setPrefWidth(45);
                seatButton.setPrefHeight(35);

                seatButton.getStyleClass().add("seat-available");

                seatButton.setOnAction(e -> handleSeatClick(seatButton, seatId));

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
    public List<String> getSelectedSeats() {
        return new ArrayList<>(selectedSeats);
    }

    @Override
    public void initialize() {
    }    
}
