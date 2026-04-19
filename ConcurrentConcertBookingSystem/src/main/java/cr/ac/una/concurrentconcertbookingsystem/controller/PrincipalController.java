package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.ResourceBundle;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.util.Duration;

public class PrincipalController extends Controller implements Initializable {

    @FXML
    private Button btnHome;
    @FXML
    private Button btnReserve;
    private Button btnBitacoraEvento;
    @FXML
    private Button btnEventLog;
    @FXML
    private Label currentDateLabel;
    @FXML
    private Label currentTimeLabel;
    @FXML
    private Label vipAvailableLabel;
    @FXML
    private Label vipReservedLabel;
    @FXML
    private Label vipSoldLabel;
    @FXML
    private Label preferentialAvailableLabel;
    @FXML
    private Label preferentialReservedLabel;
    @FXML
    private Label preferentialSoldLabel;
    @FXML
    private Label basicAvailableLabel;
    @FXML
    private Label basicReservedLabel;
    @FXML
    private Label basicSoldLabel;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private Timeline clockTimeline;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setActiveMenuButton(btnHome);
        loadZones();
        startClock();
    }

    @Override
    public void initialize() {
    }

    private void setActiveMenuButton(Button activeButton) {
        clearMenuButtonStyles();

        if (activeButton != null) {
            activeButton.getStyleClass().remove("menu-button");
            if (!activeButton.getStyleClass().contains("menu-button-active")) {
                activeButton.getStyleClass().add("menu-button-active");
            }
        }
    }

    private void clearMenuButtonStyles() {
        resetButtonStyle(btnHome);
        resetButtonStyle(btnReserve);
        resetButtonStyle(btnEventLog);
    }

    private void resetButtonStyle(Button button) {
        if (button != null) {
            button.getStyleClass().remove("menu-button-active");
            if (!button.getStyleClass().contains("menu-button")) {
                button.getStyleClass().add("menu-button");
            }
        }
    }

    private void loadZones() {
        try {
            List<Zone> zones = tcpClient.getZones();

            for (Zone zone : zones) {
                switch (zone.getName().toUpperCase()) {
                    case "VIP":
                        vipAvailableLabel.setText("Disponibles: " + zone.getAvailableSeats());
                        vipReservedLabel.setText("Reservados: " + zone.getReservedSeats());
                        vipSoldLabel.setText("Vendidos: " + zone.getSoldSeats());
                        break;
                    case "PREFERENCIAL":
                        preferentialAvailableLabel.setText("Disponibles: " + zone.getAvailableSeats());
                        preferentialReservedLabel.setText("Reservados: " + zone.getReservedSeats());
                        preferentialSoldLabel.setText("Vendidos: " + zone.getSoldSeats());
                        break;
                    case "BASICA":
                    case "GENERAL":
                        basicAvailableLabel.setText("Disponibles: " + zone.getAvailableSeats());
                        basicReservedLabel.setText("Reservados: " + zone.getReservedSeats());
                        basicSoldLabel.setText("Vendidos: " + zone.getSoldSeats());
                        break;
                    default:
                        break;
                }
            }
        } catch (IllegalStateException ex) {
            vipAvailableLabel.setText("Disponibles: N/D");
            vipReservedLabel.setText("Reservados: N/D");
            vipSoldLabel.setText("Vendidos: N/D");
            preferentialAvailableLabel.setText("Disponibles: N/D");
            preferentialReservedLabel.setText("Reservados: N/D");
            preferentialSoldLabel.setText("Vendidos: N/D");
            basicAvailableLabel.setText("Disponibles: N/D");
            basicReservedLabel.setText("Reservados: N/D");
            basicSoldLabel.setText("Vendidos: N/D");
        }
    }

    private void startClock() {
        updateDateTime();
        if (clockTimeline != null) {
            clockTimeline.stop();
        }
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> updateDateTime()));
        clockTimeline.setCycleCount(Timeline.INDEFINITE);
        clockTimeline.play();
    }

    private void updateDateTime() {
        LocalDateTime now = LocalDateTime.now();
        currentDateLabel.setText(now.format(DATE_FORMATTER));
        currentTimeLabel.setText(now.format(TIME_FORMATTER));
    }

    @FXML
    private void onActionBtnHome(ActionEvent event) {
        setActiveMenuButton(btnHome);
        FlowController.getInstance().goMain();
    }

    @FXML
    private void onActionBtnReserve(ActionEvent event) {
        setActiveMenuButton(btnReserve);
        FlowController.getInstance().goView("ReservationView");
    }

    @FXML
    private void onActionBtnEventLog(ActionEvent event) {
        setActiveMenuButton(btnEventLog);
        FlowController.getInstance().goView("EventLogView");
    }
}
