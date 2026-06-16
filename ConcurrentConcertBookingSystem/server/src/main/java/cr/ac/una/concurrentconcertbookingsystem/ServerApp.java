package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import cr.ac.una.concurrentconcertbookingsystem.simulation.TcpLoadGenerator;
import cr.ac.una.concurrentconcertbookingsystem.simulation.TcpLoadGenerator.FollowUpMode;
import cr.ac.una.concurrentconcertbookingsystem.simulation.TcpLoadGenerator.LoadGeneratorConfig;
import cr.ac.una.concurrentconcertbookingsystem.simulation.TcpLoadGenerator.LoadTestReport;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

/**
 * Ventana del servidor TCP con acceso visual al generador de carga.
 */
public class ServerApp extends Application {

    private final ConcertBookingServer server = ConcertBookingServer.getInstance();
    private boolean serverStartedByThisProcess;

    private TextField requestsField;
    private TextField workersField;
    private TextField arrivalWindowField;
    private TextArea outputArea;
    private Label statusLabel;
    private Button runLoadButton;
    private Button stopButton;

    @Override
    public void start(Stage stage) {
        try {
            server.start();
        } catch (IllegalStateException ex) {
            showMessage(Alert.AlertType.ERROR, "Servidor", ex.getMessage());
            Platform.exit();
            return;
        }

        serverStartedByThisProcess = server.isEmbeddedServerStarted();
        if (!serverStartedByThisProcess) {
            showMessage(Alert.AlertType.INFORMATION,
                    "Servidor",
                    "Ya existe un servidor activo en "
                    + server.getHost() + ":" + server.getPort() + ".");
            Platform.exit();
            return;
        }

        stage.setTitle("Servidor TCP - Concert Booking");
        stage.setScene(createScene());
        stage.setResizable(true);
        stage.setMinWidth(760);
        stage.setMinHeight(720);
        stage.setOnCloseRequest(event -> Platform.exit());
        stage.show();
    }

    @Override
    public void stop() {
        if (serverStartedByThisProcess) {
            server.stop();
        }
    }

    private Scene createScene() {
        Label titleLabel = new Label("Servidor TCP activo");
        titleLabel.setFont(Font.font("System", FontWeight.BOLD, 22));

        Label hostPortLabel = new Label("Escuchando en "
                + server.getHost() + ":" + server.getPort());
        hostPortLabel.setWrapText(true);

        Label infoLabel = new Label(
                "Puede abrir clientes en otras computadoras usando la IP del equipo servidor.\n"
                + "Tambien puede lanzar la prueba de carga concurrente desde esta misma ventana.");
        infoLabel.setWrapText(true);

        VBox headerBox = new VBox(8, titleLabel, hostPortLabel, infoLabel);

        Label formTitle = new Label("Generador de carga concurrente aleatoria");
        formTitle.setFont(Font.font("System", FontWeight.BOLD, 16));

        requestsField = new TextField("100");
        workersField = new TextField("100");
        arrivalWindowField = new TextField("0");
        Label quantityLabel = new Label("Cantidad de usuarios / transacciones:");
        Label workersLabel = new Label("Cantidad de hilos:");
        Label arrivalWindowLabel = new Label("Ventana de ingreso (ms):");
        requestsField.setMaxWidth(180);
        workersField.setMaxWidth(180);
        arrivalWindowField.setMaxWidth(180);

        Label behaviorLabel = new Label(
                "La prueba genera automaticamente usuarios, zonas, asientos y acciones.\n"
                + "Use ventana=0 para una salida simultanea real en defensa. Use 30000 para una demostracion visual.");
        behaviorLabel.setWrapText(true);

        HBox formRow = new HBox(12, quantityLabel, requestsField);
        formRow.setAlignment(Pos.CENTER_LEFT);
        HBox workerRow = new HBox(12, workersLabel, workersField);
        workerRow.setAlignment(Pos.CENTER_LEFT);
        HBox arrivalRow = new HBox(12, arrivalWindowLabel, arrivalWindowField);
        arrivalRow.setAlignment(Pos.CENTER_LEFT);

        runLoadButton = new Button("Ejecutar prueba de carga");
        runLoadButton.setDefaultButton(true);
        runLoadButton.setOnAction(event -> executeLoadTestFromUi());

        stopButton = new Button("Detener servidor");
        stopButton.setOnAction(event -> Platform.exit());

        HBox buttonBar = new HBox(12, runLoadButton, stopButton);
        buttonBar.setAlignment(Pos.CENTER_LEFT);

        statusLabel = new Label("Listo para ejecutar una prueba simultanea formal o una demostracion visible.");
        statusLabel.setWrapText(true);

        outputArea = new TextArea();
        outputArea.setEditable(false);
        outputArea.setWrapText(true);
        outputArea.setPrefRowCount(18);
        outputArea.setText("Los ingresos y resultados de los usuarios apareceran aqui en tiempo real.\n");

        VBox root = new VBox(16,
                headerBox,
                new Separator(),
                formTitle,
                formRow,
                workerRow,
                arrivalRow,
                behaviorLabel,
                buttonBar,
                statusLabel,
                outputArea);
        root.setPadding(new Insets(20));
        VBox.setVgrow(outputArea, Priority.ALWAYS);

        return new Scene(root, 820, 760);
    }

    private void executeLoadTestFromUi() {
        LoadGeneratorConfig config;
        try {
            config = buildConfigFromForm();
        } catch (IllegalArgumentException ex) {
            showMessage(Alert.AlertType.WARNING, "Generador de carga", ex.getMessage());
            return;
        }

        runLoadButton.setDisable(true);
        stopButton.setDisable(true);
        statusLabel.setText("Ejecutando prueba visible de concurrencia...");
        outputArea.setText("Preparando prueba de carga aleatoria...\n");
        appendOutput("Si la ventana es 0, la salida sera simultanea. Si es mayor a 0, la entrada sera gradual.\n");

        Task<LoadTestReport> task = new Task<>() {
            @Override
            protected LoadTestReport call() throws Exception {
                return TcpLoadGenerator.execute(config, message -> Platform.runLater(() -> appendOutput(message + "\n")));
            }
        };

        task.setOnSucceeded(event -> {
            LoadTestReport report = task.getValue();
            appendOutput("\nResumen final\n");
            appendOutput(TcpLoadGenerator.buildConsoleSummary(report));
            statusLabel.setText("Prueba terminada. CSV generado en: " + report.reportFile().toAbsolutePath());
            runLoadButton.setDisable(false);
            stopButton.setDisable(false);
        });

        task.setOnFailed(event -> {
            Throwable ex = task.getException();
            outputArea.setText("La prueba de carga fallo.\n\n"
                    + (ex == null ? "Sin detalle disponible." : ex.getMessage()));
            statusLabel.setText("La prueba no pudo completarse.");
            runLoadButton.setDisable(false);
            stopButton.setDisable(false);
        });

        Thread worker = new Thread(task, "server-load-generator-ui");
        worker.setDaemon(true);
        worker.start();
    }

    private LoadGeneratorConfig buildConfigFromForm() {
        int requests = parsePositiveInt(requestsField.getText(), "La cantidad de transacciones debe ser positiva.");
        int workers = parsePositiveInt(workersField.getText(),
                "La cantidad de hilos debe ser positiva y mayor o igual a las transacciones.");
        int arrivalWindowMillis = parseNonNegativeInt(arrivalWindowField.getText(),
                "La ventana de ingreso debe ser cero o positiva.");

        if (workers < requests) {
            throw new IllegalArgumentException("Para una prueba concurrente real, la cantidad de hilos debe ser "
                    + "mayor o igual a la cantidad de transacciones.");
        }

        return new LoadGeneratorConfig(
                "127.0.0.1",
                server.getPort(),
                requests,
                workers,
                "ALEATORIA",
                5,
                70,
                FollowUpMode.RANDOM,
                arrivalWindowMillis
        );
    }

    private void appendOutput(String text) {
        outputArea.appendText(text);
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private int parsePositiveInt(String value, String message) {
        try {
            int parsed = Integer.parseInt(requireText(value, message));
            if (parsed <= 0) {
                throw new IllegalArgumentException(message);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(message, ex);
        }
    }

    private int parseNonNegativeInt(String value, String message) {
        try {
            int parsed = Integer.parseInt(requireText(value, message));
            if (parsed < 0) {
                throw new IllegalArgumentException(message);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(message, ex);
        }
    }

    private void showMessage(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
