package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.PurchaseTicketData;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Label;

/**
 * Controlador del comprobante de compra.
 * Solo presenta los datos que la pantalla de reserva dejo en AppContext.
 */
public class PurchaseTicketController extends Controller implements Initializable {

    public static final String CONTEXT_KEY = "purchaseTicketData";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("hh:mm a");

    @FXML
    private Label motivationalLabel;
    @FXML
    private Label nameValueLabel;
    @FXML
    private Label zoneValueLabel;
    @FXML
    private Label seatsValueLabel;
    @FXML
    private Label dateValueLabel;
    @FXML
    private Label timeValueLabel;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public String getViewName() {
        return "PurchaseTicketView";
    }

    @Override
    public void initialize() {
        Object ticketObject = AppContext.getInstance().get(CONTEXT_KEY);
        if (!(ticketObject instanceof PurchaseTicketData ticketData)) {
            // Estado de respaldo por si la ventana se abre sin datos previos.
            loadFallbackState();
            return;
        }

        motivationalLabel.setText(ticketData.getMotivationalMessage());
        nameValueLabel.setText(defaultValue(ticketData.getUsername()));
        zoneValueLabel.setText(defaultValue(ticketData.getZoneName()));
        seatsValueLabel.setText(formatSeats(ticketData));

        if (ticketData.getPurchasedAt() != null) {
            dateValueLabel.setText(ticketData.getPurchasedAt().format(DATE_FORMAT));
            timeValueLabel.setText(ticketData.getPurchasedAt().format(TIME_FORMAT));
        } else {
            dateValueLabel.setText("--/--/----");
            timeValueLabel.setText("--:--");
        }
    }

    @FXML
    private void handleClose(ActionEvent event) {
        AppContext.getInstance().delete(CONTEXT_KEY);
        getStage().close();
    }

    private void loadFallbackState() {
        motivationalLabel.setText("Compra realizada con exito");
        nameValueLabel.setText("No disponible");
        zoneValueLabel.setText("No disponible");
        seatsValueLabel.setText("No disponible");
        dateValueLabel.setText("--/--/----");
        timeValueLabel.setText("--:--");
    }

    private String defaultValue(String value) {
        return value == null || value.isBlank() ? "No disponible" : value;
    }

    private String formatSeats(PurchaseTicketData ticketData) {
        Map<String, List<String>> seatsByZone = ticketData.getSeatsByZone();
        if (!seatsByZone.isEmpty()) {
            List<String> segments = new ArrayList<>();
            for (Map.Entry<String, List<String>> entry : seatsByZone.entrySet()) {
                if (entry.getValue() == null || entry.getValue().isEmpty()) {
                    continue;
                }
                segments.add(entry.getKey() + ": " + String.join(", ", entry.getValue()));
            }
            if (!segments.isEmpty()) {
                return String.join(" | ", segments);
            }
        }

        return ticketData.getSeats().isEmpty()
                ? "Sin asientos registrados"
                : ticketData.getSeats().stream().collect(Collectors.joining(", "));
    }
}
