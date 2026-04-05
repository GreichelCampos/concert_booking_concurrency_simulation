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
import cr.ac.una.concurrentconcertbookingsystem.model.Reservation;
import cr.ac.una.concurrentconcertbookingsystem.model.ReservationStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.service.LogFileService;
import cr.ac.una.concurrentconcertbookingsystem.service.ReservationService;
import cr.ac.una.concurrentconcertbookingsystem.service.ZoneFileService;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.Mensaje;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Optional;
import javafx.scene.control.Alert;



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
    private final ReservationService reservationFileService = new ReservationService();
    private final ZoneFileService zoneFileService = new ZoneFileService();
    private final LogFileService logFileService = new LogFileService();
    private String currentReservationId;
    private final Mensaje mensaje = new Mensaje();
    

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

    String currentUser = (String) AppContext.getInstance().get("currentUser");
    if (currentUser == null || currentUser.isBlank()) {
        systemMessageLabel.setText("No hay un usuario activo en el sistema.");
        return;
    }

    Optional<Reservation> activeReservation = reservationFileService.findActiveReservationByUsername(currentUser);
    if (activeReservation.isPresent()) {
        systemMessageLabel.setText("Ya existe una reserva activa para este usuario.");
        return;
    }

    String selectedZone = zoneComboBox.getValue();

    List<Zone> zones = zoneFileService.getZones();
    Zone zone = zones.stream()
            .filter(z -> z.getName().equalsIgnoreCase(selectedZone))
            .findFirst()
            .orElse(null);

    if (zone == null) {
        systemMessageLabel.setText("No se encontró la zona seleccionada.");
        return;
    }

    // Validar que los asientos sigan disponibles
    for (String seatId : selectedSeats) {
        Seat seat = findSeatBySeatId(zone, seatId);

        if (seat == null) {
            systemMessageLabel.setText("No se encontró el asiento " + seatId + ".");
            return;
        }

        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            systemMessageLabel.setText("El asiento " + seatId + " ya no está disponible.");
            return;
        }
    }

    String reservationId = "RES-" + System.currentTimeMillis();
    String now = LocalDateTime.now().toString();

    // Actualizar asientos a RESERVED
    for (String seatId : selectedSeats) {
        Seat seat = findSeatBySeatId(zone, seatId);
        seat.setStatus(SeatStatus.RESERVED);
        seat.setReservedBy(currentUser);
        seat.setReservationId(reservationId);
        seat.setUpdatedAt(now);
    }

    zoneFileService.saveZone(zone);

    Reservation reservation = new Reservation(
            reservationId,
            currentUser,
            selectedZone,
            new ArrayList<>(selectedSeats),
            ReservationStatus.ACTIVE,
            now,
            null
    );

    reservationFileService.save(reservation);
    logFileService.appendLog("El usuario " + currentUser
            + " realizó una reserva en la zona " + selectedZone
            + " para los asientos " + selectedSeats + ".");

    currentReservationId = reservationId;
    hasActiveReservation = true;
    purchaseCompleted = false;

    reservationStatusLabel.setText("Reserva activa");
    systemMessageLabel.setText("Asientos reservados correctamente.");

    updateButtonsState();
}

@FXML
private void handleBuy(ActionEvent event) {
    if (!hasActiveReservation || currentReservationId == null) {
        systemMessageLabel.setText("No hay una reserva activa para comprar.");
        return;
    }

    String currentUser = (String) AppContext.getInstance().get("currentUser");
    if (currentUser == null || currentUser.isBlank()) {
        mensaje.show(Alert.AlertType.ERROR, "Error", "No hay un usuario activo en el sistema.");
        return;
    }

    Optional<Reservation> reservationOpt = reservationFileService.findActiveReservationByUsername(currentUser);
    if (reservationOpt.isEmpty()) {
        mensaje.show(Alert.AlertType.ERROR, "Error", "No se encontró una reserva activa.");
        return;
    }

    Reservation reservation = reservationOpt.get();

    List<Zone> zones = zoneFileService.getZones();
    Zone zone = zones.stream()
            .filter(z -> z.getName().equalsIgnoreCase(reservation.getZoneName()))
            .findFirst()
            .orElse(null);

    if (zone == null) {
        mensaje.show(Alert.AlertType.ERROR, "Error", "No se encontró la zona de la reserva.");
        return;
    }

    String now = LocalDateTime.now().toString();

    for (String seatId : reservation.getSeats()) {
        Seat seat = findSeatBySeatId(zone, seatId);
        if (seat == null) {
            mensaje.show(Alert.AlertType.ERROR, "Error", "No se encontró el asiento " + seatId + ".");
            return;
        }

        if (seat.getStatus() != SeatStatus.RESERVED) {
            mensaje.show(Alert.AlertType.ERROR, "Error", "El asiento " + seatId + " no está reservado.");
            return;
        }

        seat.setStatus(SeatStatus.SOLD);
        seat.setUpdatedAt(now);
    }

    zoneFileService.saveZone(zone);

    reservation.setStatus(ReservationStatus.PURCHASED);
    reservationFileService.update(reservation);

    logFileService.appendLog("El usuario " + currentUser
            + " compró los asientos " + reservation.getSeats()
            + " en la zona " + reservation.getZoneName() + ".");

    purchaseCompleted = true;
    hasActiveReservation = false;
    currentReservationId = null;

    reservationStatusLabel.setText("Compra confirmada");
    systemMessageLabel.setText("Compra realizada con éxito.");

    clearSeatSelection();
    updateButtonsState();
}

 @FXML
private void handleCancelReservation(ActionEvent event) {
    if (!hasActiveReservation || currentReservationId == null) {
        systemMessageLabel.setText("No hay una reserva activa para cancelar.");
        return;
    }

    String currentUser = (String) AppContext.getInstance().get("currentUser");
    if (currentUser == null || currentUser.isBlank()) {
        mensaje.show(Alert.AlertType.ERROR, "Error", "No hay un usuario activo en el sistema.");
        return;
    }

    Optional<Reservation> reservationOpt = reservationFileService.findActiveReservationByUsername(currentUser);
    if (reservationOpt.isEmpty()) {
        mensaje.show(Alert.AlertType.ERROR, "Error", "No se encontró una reserva activa.");
        return;
    }

    Reservation reservation = reservationOpt.get();

    List<Zone> zones = zoneFileService.getZones();
    Zone zone = zones.stream()
            .filter(z -> z.getName().equalsIgnoreCase(reservation.getZoneName()))
            .findFirst()
            .orElse(null);

    if (zone == null) {
        mensaje.show(Alert.AlertType.ERROR, "Error", "No se encontró la zona de la reserva.");
        return;
    }

    String now = LocalDateTime.now().toString();

    for (String seatId : reservation.getSeats()) {
        Seat seat = findSeatBySeatId(zone, seatId);
        if (seat != null) {
            seat.setStatus(SeatStatus.AVAILABLE);
            seat.setReservedBy(null);
            seat.setReservationId(null);
            seat.setUpdatedAt(now);
        }
    }

    zoneFileService.saveZone(zone);

    reservation.setStatus(ReservationStatus.CANCELLED);
    reservationFileService.update(reservation);

    logFileService.appendLog("El usuario " + currentUser
            + " canceló la reserva de los asientos " + reservation.getSeats()
            + " en la zona " + reservation.getZoneName() + ".");

    hasActiveReservation = false;
    purchaseCompleted = false;
    currentReservationId = null;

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
    
private Seat findSeatBySeatId(Zone zone, String seatId) {
    Seat[][] matrix = zone.getSeatMatrix();

    for (Seat[] rowSeats : matrix) {
        for (Seat seat : rowSeats) {
            String currentSeatId = buildSeatId(seat.getRow(), seat.getColumn());
            if (currentSeatId.equals(seatId)) {
                return seat;
            }
        }
    }

    return null;
}

private String buildSeatId(int row, int column) {
    char rowLetter = (char) ('A' + row);
    return rowLetter + String.valueOf(column + 1);
}
    }
