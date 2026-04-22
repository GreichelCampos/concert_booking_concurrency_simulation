package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.io.IOException;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

/**
 * Aplicacion JavaFX del cliente.
 * Antes de abrir pantallas valida que el servidor TCP este disponible.
 */
public class App extends Application {

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();

    @Override
    public void start(Stage stage) throws IOException {
        // El cliente solo abre si el servidor ya esta activo.
        if (!tcpClient.isServerReachable()) {
            showServerUnavailableMessage();
            Platform.exit();
            return;
        }

        FlowController.getInstance().InitializeFlow(stage, null);
        FlowController.getInstance().goViewOnMainStage("IntroView");
    }

    private void showServerUnavailableMessage() {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Servidor no disponible");
        alert.setHeaderText("Debe iniciar el servidor antes de abrir clientes.");
        alert.setContentText("Ejecute ServerLauncher.java y luego abra las instancias cliente. "
                + "Host: " + ConcertBookingServer.DEFAULT_HOST
                + " | Puerto: " + ConcertBookingServer.DEFAULT_PORT);
        alert.showAndWait();
    }
}
