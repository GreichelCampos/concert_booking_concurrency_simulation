package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.io.IOException;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

/**
 * Aplicacion JavaFX del cliente.
 * Antes de abrir pantallas valida que el servidor TCP este disponible.
 */
public class App extends Application {

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();
    private boolean exitReleaseHandled;

    @Override
    public void start(Stage stage) throws IOException {
        // El cliente solo abre si el servidor ya esta activo.
        if (!tcpClient.isServerReachable()) {
            showServerUnavailableMessage();
            Platform.exit();
            return;
        }

        stage.setOnCloseRequest(this::handleMainStageClose);
        FlowController.getInstance().InitializeFlow(stage, null);
        FlowController.getInstance().goViewOnMainStage("IntroView");
    }

    @Override
    public void stop() {
        releaseActiveReservationIfNeeded();
    }

    private void handleMainStageClose(WindowEvent event) {
        releaseActiveReservationIfNeeded();
    }

    private void releaseActiveReservationIfNeeded() {
        if (exitReleaseHandled) {
            return;
        }

        exitReleaseHandled = true;
        Object currentUser = AppContext.getInstance().get("currentUser");
        if (currentUser instanceof String username && !username.isBlank()) {
            tcpClient.releaseActiveReservationOnExit(username);
            AppContext.getInstance().delete("currentUser");
        }
    }

    private void showServerUnavailableMessage() {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Servidor no disponible");
        alert.setHeaderText("Debe iniciar el servidor antes de abrir clientes.");
        alert.setContentText("Ejecute ServerLauncher.java y luego abra las instancias cliente. "
                + "Host configurado: " + tcpClient.getHost()
                + " | Puerto: " + tcpClient.getPort());
        alert.showAndWait();
    }
}
