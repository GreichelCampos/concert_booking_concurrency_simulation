package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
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
import javafx.util.Duration;

public class PrincipalController extends Controller implements Initializable {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    @FXML
    private Button btnHome;
    @FXML
    private Button btnReserve;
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
    private Timeline refreshTimeline;
    private boolean refreshInProgress;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        startRefreshLoop();
    }

    @Override
    public void initialize() {
        setActiveMenuButton(btnHome);
        refreshDashboardAsync();
        startRefreshLoop();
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

    private void startRefreshLoop() {
        if (refreshTimeline != null) {
            refreshTimeline.stop();
        }

        refreshTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> refreshDashboardAsync()));
        refreshTimeline.setCycleCount(Timeline.INDEFINITE);
        refreshTimeline.play();
    }

    private void refreshDashboardAsync() {
        updateDateTime();

        if (refreshInProgress) {
            return;
        }

        refreshInProgress = true;
        CompletableFuture
                .supplyAsync(tcpClient::getZones)
                .whenComplete((zones, throwable) -> Platform.runLater(() -> {
                    refreshInProgress = false;
                    if (throwable == null && zones != null) {
                        loadZones(zones);
                    }
                }));
    }

    private void updateDateTime() {
        LocalDateTime now = LocalDateTime.now();
        currentDateLabel.setText(now.format(DATE_FORMATTER));
        currentTimeLabel.setText(now.format(TIME_FORMATTER));
    }

    private void loadZones(List<Zone> zones) {
        for (Zone zone : zones) {
            switch (zone.getName().toUpperCase()) {
                case "VIP" -> {
                    vipAvailableLabel.setText("Disponibles: " + zone.getAvailableSeats());
                    vipReservedLabel.setText("Reservados: " + zone.getReservedSeats());
                    vipSoldLabel.setText("Vendidos: " + zone.getSoldSeats());
                }
                case "PREFERENCIAL" -> {
                    preferentialAvailableLabel.setText("Disponibles: " + zone.getAvailableSeats());
                    preferentialReservedLabel.setText("Reservados: " + zone.getReservedSeats());
                    preferentialSoldLabel.setText("Vendidos: " + zone.getSoldSeats());
                }
                case "GENERAL", "BASICA" -> {
                    basicAvailableLabel.setText("Disponibles: " + zone.getAvailableSeats());
                    basicReservedLabel.setText("Reservados: " + zone.getReservedSeats());
                    basicSoldLabel.setText("Vendidos: " + zone.getSoldSeats());
                }
                default -> {
                }
            }
        }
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
}
