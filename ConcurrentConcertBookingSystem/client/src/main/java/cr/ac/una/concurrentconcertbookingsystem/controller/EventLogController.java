package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.util.Mensaje;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Control;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.text.Text;
import javafx.util.Duration;

/**
 * Controlador de la bitacora del evento.
 * Carga los registros del servidor para revisar acciones de usuarios,
 * reservas, compras y vencimientos.
 */
public class EventLogController extends Controller implements Initializable {

    private static final double BITACORA_REFRESH_INTERVAL_SECONDS = 2.0;

    @FXML
    private TableView<LogEntry> tbBitacora;
    @FXML
    private TableColumn<LogEntry, String> colTimestamp;
    @FXML
    private TableColumn<LogEntry, String> colHilo;
    @FXML
    private TableColumn<LogEntry, String> colCliente;
    @FXML
    private TableColumn<LogEntry, String> colOperacion;
    @FXML
    private TableColumn<LogEntry, String> colZona;
    @FXML
    private TableColumn<LogEntry, String> colAsiento;
    @FXML
    private TableColumn<LogEntry, Integer> colFila;
    @FXML
    private TableColumn<LogEntry, Integer> colColumna;
    @FXML
    private TableColumn<LogEntry, String> colAnterior;
    @FXML
    private TableColumn<LogEntry, String> colNuevo;
    @FXML
    private TableColumn<LogEntry, String> colResultado;
    @FXML
    private TableColumn<LogEntry, String> colMensaje;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final Mensaje mensaje = new Mensaje();
    private Timeline bitacoraRefreshTimeline;
    private boolean refreshInProgress;
    private boolean initialized;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        colTimestamp.setCellValueFactory(new PropertyValueFactory<>("timestamp"));
        colHilo.setCellValueFactory(new PropertyValueFactory<>("threadName"));
        colCliente.setCellValueFactory(new PropertyValueFactory<>("client"));
        colOperacion.setCellValueFactory(new PropertyValueFactory<>("operation"));
        colZona.setCellValueFactory(new PropertyValueFactory<>("zone"));
        colAsiento.setCellValueFactory(new PropertyValueFactory<>("seatId"));
        colFila.setCellValueFactory(new PropertyValueFactory<>("row"));
        colColumna.setCellValueFactory(new PropertyValueFactory<>("column"));
        colAnterior.setCellValueFactory(new PropertyValueFactory<>("previousStatus"));
        colNuevo.setCellValueFactory(new PropertyValueFactory<>("newStatus"));
        colResultado.setCellValueFactory(new PropertyValueFactory<>("result"));
        colMensaje.setCellValueFactory(new PropertyValueFactory<>("message"));
        colHilo.setCellFactory(column -> createWrappingCell(colHilo, this::translateThreadName));
        colOperacion.setCellFactory(column -> createWrappingCell(colOperacion, this::translateOperation));
        colAnterior.setCellFactory(column -> createWrappingCell(colAnterior, this::translateStatus));
        colNuevo.setCellFactory(column -> createWrappingCell(colNuevo, this::translateStatus));
        colResultado.setCellFactory(column -> createWrappingCell(colResultado, this::translateResult));
        colMensaje.setCellFactory(column -> createWrappingCell(colMensaje));
        tbBitacora.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        tbBitacora.setFixedCellSize(-1);
        tbBitacora.sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (newScene == null) {
                detenerAutoRefreshBitacora();
                return;
            }

            iniciarAutoRefreshBitacora();
            refrescarBitacora(false);
        });
    }

    @Override
    public void initialize() {
        if (initialized) {
            iniciarAutoRefreshBitacora();
            refrescarBitacora(false);
            return;
        }

        initialized = true;
        tbBitacora.setItems(FXCollections.observableArrayList());
        refrescarBitacora(true);
        iniciarAutoRefreshBitacora();
    }

    private void iniciarAutoRefreshBitacora() {
        if (bitacoraRefreshTimeline != null) {
            return;
        }

        bitacoraRefreshTimeline = new Timeline(
                new KeyFrame(Duration.seconds(BITACORA_REFRESH_INTERVAL_SECONDS), event -> {
                    if (!isViewAttached()) {
                        detenerAutoRefreshBitacora();
                        return;
                    }
                    refrescarBitacora(false);
                })
        );
        bitacoraRefreshTimeline.setCycleCount(Timeline.INDEFINITE);
        bitacoraRefreshTimeline.play();
    }

    private void detenerAutoRefreshBitacora() {
        if (bitacoraRefreshTimeline != null) {
            bitacoraRefreshTimeline.stop();
            bitacoraRefreshTimeline = null;
        }
    }

    private void refrescarBitacora(boolean showErrorDialog) {
        if (refreshInProgress || !isViewAttached()) {
            return;
        }

        refreshInProgress = true;
        CompletableFuture
                .supplyAsync(tcpClient::getLogs)
                .whenComplete((logs, throwable) -> Platform.runLater(() -> {
                    refreshInProgress = false;
                    loadLogsResult(logs, throwable, showErrorDialog);
                }));
    }

    private void loadLogsResult(List<LogEntry> logs, Throwable throwable, boolean showErrorDialog) {
        if (throwable == null && logs != null) {
            tbBitacora.setItems(FXCollections.observableArrayList(logs));
            System.out.println("Bitacora actualizada automaticamente");
            return;
        }

        tbBitacora.setItems(FXCollections.observableArrayList());
        if (!showErrorDialog) {
            return;
        }

        Throwable cause = throwable == null || throwable.getCause() == null ? throwable : throwable.getCause();
        String message = cause == null ? "No fue posible cargar la bitacora." : cause.getMessage();
        mensaje.showModal(Alert.AlertType.ERROR, "Bitacora", getStage(), message);
    }

    private TableCell<LogEntry, String> createWrappingCell(TableColumn<LogEntry, String> targetColumn) {
        return createWrappingCell(targetColumn, item -> item);
    }

    private TableCell<LogEntry, String> createWrappingCell(TableColumn<LogEntry, String> targetColumn,
            java.util.function.Function<String, String> formatter) {
        return new TableCell<>() {
            private final Text text = new Text();

            {
                text.wrappingWidthProperty().bind(targetColumn.widthProperty().subtract(24));
                setGraphic(text);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setPrefHeight(Control.USE_COMPUTED_SIZE);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null || item.isBlank()) {
                    text.setText("");
                    setGraphic(null);
                    return;
                }

                text.setText(formatter.apply(item));
                setGraphic(text);
            }
        };
    }

    private String translateThreadName(String threadName) {
        return switch (normalizeKey(threadName)) {
            case "CONCERT_BOOKING_SERVER_WORKER" -> "Hilo de atencion TCP";
            case "CONCERT_BOOKING_SERVER_ACCEPTOR" -> "Hilo receptor TCP";
            case "RESERVATION_TTL_CLEANER" -> "Liberador por expiracion";
            case "SERVER_LOAD_GENERATOR_UI" -> "Generador de carga visual";
            case "CONCERT_BOOKING_SERVER_CONSOLE_SHUTDOWN" -> "Cierre del servidor por consola";
            default -> threadName;
        };
    }

    private String translateOperation(String operation) {
        return switch (normalizeKey(operation)) {
            case "AUTH_LOGIN" -> "Inicio de sesion";
            case "AUTH_REGISTER" -> "Registro de usuario";
            case "AUTH_REGISTER_OR_LOGIN" -> "Registro o inicio de sesion";
            case "SEAT_TOGGLE_SELECT" -> "Seleccion de asiento";
            case "SEAT_TOGGLE_RELEASE" -> "Liberacion de asiento";
            case "RESERVE_SEATS" -> "Reserva temporal";
            case "RESERVATION_UPDATED" -> "Reserva actualizada";
            case "RESERVATION_RELEASE" -> "Liberacion de reserva";
            case "RESERVATION_EMPTIED" -> "Reserva vaciada";
            case "CLIENT_EXIT_RELEASE" -> "Liberacion por cierre de cliente";
            case "CONFIRM_PURCHASE" -> "Confirmacion de compra";
            case "PURCHASE_CONFIRMED" -> "Compra confirmada";
            case "TCP_ACCEPT_ERROR" -> "Error al aceptar conexion";
            case "TCP_ACCEPTOR_INTERRUPTED" -> "Interrupcion del servidor TCP";
            case "TCP_PROCESS_ERROR" -> "Error al procesar conexion";
            case "STARTUP_CLEANUP" -> "Limpieza de arranque";
            case "LEGACY_EVENT" -> "Evento heredado";
            default -> operation;
        };
    }

    private String translateStatus(String status) {
        return switch (normalizeKey(status)) {
            case "AVAILABLE" -> "Disponible";
            case "RESERVED" -> "Reservado";
            case "SOLD" -> "Vendido";
            case "ACTIVE" -> "Activa";
            case "PURCHASED" -> "Comprada";
            case "CANCELLED" -> "Cancelada";
            case "EXPIRED" -> "Expirada";
            default -> status;
        };
    }

    private String translateResult(String result) {
        return switch (normalizeKey(result)) {
            case "SUCCESS" -> "Exito";
            case "REJECTED" -> "Rechazada";
            case "INFO" -> "Informativo";
            case "PURCHASED" -> "Comprada";
            case "CANCELLED" -> "Cancelada";
            case "EXPIRED" -> "Expirada";
            case "RELEASED" -> "Liberada";
            default -> result;
        };
    }

    private String normalizeKey(String value) {
        return value == null ? "" : value.trim().replace('-', '_').replace(' ', '_').toUpperCase(Locale.ROOT);
    }

    private boolean isViewAttached() {
        return tbBitacora != null && tbBitacora.getScene() != null;
    }
}
