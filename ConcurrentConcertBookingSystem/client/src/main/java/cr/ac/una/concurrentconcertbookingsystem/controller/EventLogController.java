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
    private TableColumn<LogEntry, String> colFecha;
    @FXML
    private TableColumn<LogEntry, String> colHora;
    @FXML
    private TableColumn<LogEntry, String> colAccion;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private final Mensaje mensaje = new Mensaje();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        colFecha.setCellValueFactory(new PropertyValueFactory<>("date"));
        colHora.setCellValueFactory(new PropertyValueFactory<>("time"));
        colAccion.setCellValueFactory(new PropertyValueFactory<>("action"));
        colAccion.setCellFactory(column -> createWrappingCell());
        tbBitacora.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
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

    private TableCell<LogEntry, String> createWrappingCell() {
        return new TableCell<>() {
            private final Text text = new Text();

            {
                text.wrappingWidthProperty().bind(colAccion.widthProperty().subtract(24));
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
