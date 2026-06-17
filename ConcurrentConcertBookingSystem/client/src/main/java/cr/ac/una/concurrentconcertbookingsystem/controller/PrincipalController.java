package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.ZoneSummary;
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
import javafx.scene.layout.AnchorPane;
import javafx.util.Duration;

/**
 * Controlador del panel principal.
 * Resume la disponibilidad por zona y permite navegar a reservas o bitacora.
 */
public class PrincipalController extends Controller implements Initializable {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final double DASHBOARD_REFRESH_INTERVAL_SECONDS = 1.0;

    @FXML
    private AnchorPane rootPane;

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
    private Timeline clockTimeline;
    private Timeline dashboardRefreshTimeline;
    private boolean refreshInProgress;
    private boolean initialized;
    private boolean navigationInProgress;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        initializeDashboard();
    }

    @Override
    public void initialize() {
        initializeDashboard();
    }

    private void initializeDashboard() {
        if (initialized) {
            return;
        }

        initialized = true;
        setActiveMenuButton(btnHome);
        updateDateTime();
        setLoadingZoneLabels();
        refrescarEstadoZonas();
        startClockLoop();
        iniciarAutoRefreshDashboard();
    }

    @FXML
    private void onActionBtnHome(ActionEvent event) {
        setActiveMenuButton(btnHome);
        refrescarEstadoZonas();
        stopClockLoop();
        FlowController.getInstance().goMain();
    }

    @FXML
    private void onActionBtnReserve(ActionEvent event) {
        if (navigationInProgress) {
            return;
        }
        navigationInProgress = true;
        disableMenuButtons(true);
        setActiveMenuButton(btnReserve);
        FlowController.getInstance().goView("ReservationView");
        Platform.runLater(() -> {
            disableMenuButtons(false);
            navigationInProgress = false;
        });
    }

    @FXML
    private void onActionBtnEventLog(ActionEvent event) {
        if (navigationInProgress) {
            return;
        }
        navigationInProgress = true;
        disableMenuButtons(true);
        setActiveMenuButton(btnEventLog);
        FlowController.getInstance().goView("EventLogView");
        Platform.runLater(() -> {
            disableMenuButtons(false);
            navigationInProgress = false;
        });
    }

    private void startClockLoop() {
        if (clockTimeline != null) {
            clockTimeline.stop();
        }

        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> updateDateTime()));
        clockTimeline.setCycleCount(Timeline.INDEFINITE);
        clockTimeline.play();
    }

    private void iniciarAutoRefreshDashboard() {
        if (dashboardRefreshTimeline != null) {
            return;
        }

        dashboardRefreshTimeline = new Timeline(
                new KeyFrame(Duration.seconds(DASHBOARD_REFRESH_INTERVAL_SECONDS), event -> {
                    if (!isViewAttached()) {
                        detenerAutoRefreshDashboard();
                        return;
                    }
                    refrescarEstadoZonas();
                })
        );
        dashboardRefreshTimeline.setCycleCount(Timeline.INDEFINITE);
        dashboardRefreshTimeline.play();
    }

    private void stopClockLoop() {
        if (clockTimeline != null) {
            clockTimeline.stop();
            clockTimeline = null;
        }
    }

    private void detenerAutoRefreshDashboard() {
        if (dashboardRefreshTimeline != null) {
            dashboardRefreshTimeline.stop();
            dashboardRefreshTimeline = null;
        }
    }

    private void disableMenuButtons(boolean disabled) {
        btnHome.setDisable(disabled);
        btnReserve.setDisable(disabled);
        btnEventLog.setDisable(disabled);
    }

    private void refrescarEstadoZonas() {
        if (!isViewAttached()) {
            return;
        }

        updateDateTime();

        if (refreshInProgress) {
            return;
        }

        // El tablero consulta al servidor en segundo plano para mantener fluida
        // la navegacion de JavaFX.
        refreshInProgress = true;
        CompletableFuture
                .supplyAsync(tcpClient::getZoneSummaries)
                .whenComplete((zones, throwable) -> Platform.runLater(() -> {
                    refreshInProgress = false;
                    if (throwable == null && zones != null) {
                        loadZoneSummaries(zones);
                        System.out.println("Dashboard actualizado automaticamente");
                    } else {
                        setUnavailableZoneLabels();
                    }
                }));
    }

    private void updateDateTime() {
        LocalDateTime now = LocalDateTime.now();
        currentDateLabel.setText(now.format(DATE_FORMATTER));
        currentTimeLabel.setText(now.format(TIME_FORMATTER));
    }

    private void setLoadingZoneLabels() {
        vipAvailableLabel.setText("Disponibles: cargando...");
        vipReservedLabel.setText("Reservados: cargando...");
        vipSoldLabel.setText("Vendidos: cargando...");
        preferentialAvailableLabel.setText("Disponibles: cargando...");
        preferentialReservedLabel.setText("Reservados: cargando...");
        preferentialSoldLabel.setText("Vendidos: cargando...");
        basicAvailableLabel.setText("Disponibles: cargando...");
        basicReservedLabel.setText("Reservados: cargando...");
        basicSoldLabel.setText("Vendidos: cargando...");
    }

    private void setUnavailableZoneLabels() {
        vipAvailableLabel.setText("Disponibles: --");
        vipReservedLabel.setText("Reservados: --");
        vipSoldLabel.setText("Vendidos: --");
        preferentialAvailableLabel.setText("Disponibles: --");
        preferentialReservedLabel.setText("Reservados: --");
        preferentialSoldLabel.setText("Vendidos: --");
        basicAvailableLabel.setText("Disponibles: --");
        basicReservedLabel.setText("Reservados: --");
        basicSoldLabel.setText("Vendidos: --");
    }

    private void loadZoneSummaries(List<ZoneSummary> zones) {
        for (ZoneSummary zone : zones) {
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

    private boolean isViewAttached() {
        return rootPane != null && rootPane.getScene() != null;
    }
}
