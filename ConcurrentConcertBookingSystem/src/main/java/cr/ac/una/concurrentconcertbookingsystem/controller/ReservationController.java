package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import cr.ac.una.concurrentconcertbookingsystem.controller.SeatSelectionController;

/**
 * FXML Controller class
 *
 * @author Massi
 */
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
    private boolean hasActiveReservation = false;
    private boolean purchaseCompleted = false;
    

    /**
     * Initializes the controller class.
     */
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // TODO
    }  
    
        @Override
    public String getViewName() {
        return "ReservationView";
    }

    private void loadZones() {
        zoneComboBox.setItems(FXCollections.observableArrayList(
                "VIP",
                "Preferencial",
                "General"
        ));
    }

    private void configureInitialState() {
        userLabel.setText("Usuario: Massiel");
        eventStatusLabel.setText("Evento: ACTIVO");
        selectedSeatsField.setText("");
        reservationStatusLabel.setText("Sin reserva activa");
        systemMessageLabel.setText("Listo.");

        reserveButton.setDisable(true);
        buyButton.setDisable(true);
        cancelReservationButton.setDisable(true);
    }


    private void configureZoneListener() {
        zoneComboBox.valueProperty().addListener((observable, oldValue, newValue) -> {
            clearSeatSelection();
            hasActiveReservation = false;
            purchaseCompleted = false;
            reservationStatusLabel.setText("Sin reserva activa");

            if (newValue != null) {
                systemMessageLabel.setText("Zona seleccionada: " + newValue);
            } else {
                systemMessageLabel.setText("Listo.");
            }

            updateButtonsState();
        });
    }


    @FXML
    private void handleSelectSeats(ActionEvent event) {
                    String selectedZone = zoneComboBox.getValue();

    if (selectedZone == null || selectedZone.isBlank()) {
        systemMessageLabel.setText("Debe seleccionar una zona primero.");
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

    if (seats != null && !seats.isEmpty()) {
        selectedSeats.clear();
        selectedSeats.addAll(seats);

        selectedSeatsField.setText(formatSelectedSeats(selectedSeats));
        systemMessageLabel.setText("Asientos seleccionados correctamente.");

        if (!hasActiveReservation) {
            reserveButton.setDisable(false);
        }
    } else {
        systemMessageLabel.setText("No se seleccionaron asientos.");
    }

    updateButtonsState();
    }

    @FXML
    private void handleReserve(ActionEvent event) {
        if (!validateZoneSelected()) {
        systemMessageLabel.setText("Debe seleccionar una zona.");
            return;
        }

        if (selectedSeats.isEmpty()) {
            systemMessageLabel.setText("Debe seleccionar al menos un asiento.");
            return;
        }

        hasActiveReservation = true;
        purchaseCompleted = false;

        reservationStatusLabel.setText("Reserva activa");
        systemMessageLabel.setText("Asientos reservados correctamente.");

        updateButtonsState();
    }

    @FXML
    private void handleBuy(ActionEvent event) {
        if (!hasActiveReservation) {
            systemMessageLabel.setText("No hay una reserva activa para comprar.");
            return;
        }

        purchaseCompleted = true;
        hasActiveReservation = false;

        reservationStatusLabel.setText("Compra confirmada");
        systemMessageLabel.setText("Compra realizada con éxito.");

        clearSeatSelection();
        updateButtonsState();
    }
    

    @FXML
    private void handleCancelReservation(ActionEvent event) {
        if (!hasActiveReservation) {
        systemMessageLabel.setText("No hay una reserva activa para cancelar.");
            return;
        }

        hasActiveReservation = false;
        purchaseCompleted = false;

        reservationStatusLabel.setText("Sin reserva activa");
        systemMessageLabel.setText("Reserva cancelada correctamente.");

        clearSeatSelection();
        updateButtonsState();
    }

    @FXML
    private void handleBack(ActionEvent event) {
      FlowController.getInstance().goView("PrincipalView");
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

    private List<String> mockSeatsByZone(String zone) {
        return switch (zone) {
            case "VIP" -> List.of("A1", "A2");
            case "Preferencial" -> List.of("B3", "B4");
            case "General" -> List.of("C5", "C6");
            default -> List.of();
        };
                }
        
    @Override
    public void initialize() {
        loadZones();
        configureInitialState();
        configureZoneListener();

    }
    }
