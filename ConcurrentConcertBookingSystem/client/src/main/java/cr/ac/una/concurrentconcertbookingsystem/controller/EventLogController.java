package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.util.Mensaje;
import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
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

/**
 * Controlador de la bitacora del evento.
 * Carga los registros del servidor para revisar acciones de usuarios,
 * reservas, compras y vencimientos.
 */
public class EventLogController extends Controller implements Initializable {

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
        colMensaje.setCellFactory(column -> createWrappingCell(colMensaje));
        tbBitacora.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        tbBitacora.setFixedCellSize(-1);
    }

    @Override
    public void initialize() {
        tbBitacora.setItems(FXCollections.observableArrayList());
        // La bitacora puede crecer, por eso se carga sin bloquear la interfaz.
        CompletableFuture
                .supplyAsync(tcpClient::getLogs)
                .whenComplete((logs, throwable) -> Platform.runLater(() -> loadLogsResult(logs, throwable)));
    }

    private void loadLogsResult(List<LogEntry> logs, Throwable throwable) {
        if (throwable == null && logs != null) {
            tbBitacora.setItems(FXCollections.observableArrayList(logs));
            return;
        }

        tbBitacora.setItems(FXCollections.observableArrayList());
        Throwable cause = throwable == null || throwable.getCause() == null ? throwable : throwable.getCause();
        String message = cause == null ? "No fue posible cargar la bitacora." : cause.getMessage();
        mensaje.showModal(Alert.AlertType.ERROR, "Bitacora", getStage(), message);
    }

    private TableCell<LogEntry, String> createWrappingCell(TableColumn<LogEntry, String> targetColumn) {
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

                text.setText(item);
                setGraphic(text);
            }
        };
    }
}
