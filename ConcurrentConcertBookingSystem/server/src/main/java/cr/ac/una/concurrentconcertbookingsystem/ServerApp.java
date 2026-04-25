package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

/**
 * Ventana sencilla para mantener activo el servidor TCP.
 */
public class ServerApp extends Application {

    private final ConcertBookingServer server = ConcertBookingServer.getInstance();
    private boolean serverStartedByThisProcess;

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

        // La ventana deja visible que el servidor esta corriendo.
        stage.setTitle("Servidor TCP - Concert Booking");
        stage.setScene(createScene());
        stage.setResizable(false);
        stage.setOnCloseRequest(event -> Platform.exit());
        stage.show();
    }

    @Override
    public void stop() {
        // Si esta instancia fue la que levanto el servidor, tambien lo apaga.
        if (serverStartedByThisProcess) {
            server.stop();
        }
    }

    private Scene createScene() {
        Label titleLabel = new Label("Servidor TCP activo");
        titleLabel.setFont(Font.font("System", FontWeight.BOLD, 20));

        Label hostPortLabel = new Label("Escuchando en "
                + server.getHost() + ":" + server.getPort());
        hostPortLabel.setWrapText(true);

        Label infoLabel = new Label(
                "Puede abrir instancias cliente en cualquier momento.\n"
                + "Para detener el servidor, cierre esta ventana o use el boton.");
        infoLabel.setWrapText(true);

        Label networkLabel = new Label(
                "Si el cliente corre en otra computadora, use la IP del equipo servidor.");
        networkLabel.setWrapText(true);

        Button stopButton = new Button("Detener servidor");
        stopButton.setDefaultButton(true);
        // El boton cierra la app del servidor y dispara stop().
        stopButton.setOnAction(event -> Platform.exit());

        VBox root = new VBox(14, titleLabel, hostPortLabel, infoLabel, networkLabel, stopButton);
        root.setPadding(new Insets(20));
        root.setAlignment(Pos.CENTER_LEFT);

        return new Scene(root, 430, 260);
    }

    private void showMessage(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
