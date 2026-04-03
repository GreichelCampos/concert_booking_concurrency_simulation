package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import cr.ac.una.concurrentconcertbookingsystem.service.LogFileService;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;

public class EventLogController extends Controller implements Initializable {

    @FXML
    private TableView<LogEntry> tbBitacora;
    @FXML
    private TableColumn<LogEntry, String> colFecha;
    @FXML
    private TableColumn<LogEntry, String> colHora;
    @FXML
    private TableColumn<LogEntry, String> colAccion;

    private final LogFileService logFileService = new LogFileService();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        colFecha.setCellValueFactory(new PropertyValueFactory<>("date"));
        colHora.setCellValueFactory(new PropertyValueFactory<>("time"));
        colAccion.setCellValueFactory(new PropertyValueFactory<>("action"));
        tbBitacora.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    @Override
    public void initialize() {
        tbBitacora.setItems(FXCollections.observableArrayList(logFileService.getLogs()));
    }
}
