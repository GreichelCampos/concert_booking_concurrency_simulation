package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.TcpConnectionSettings;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.io.IOException;
import java.util.Optional;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

/**
 * Aplicacion JavaFX del cliente.
 * Antes de abrir pantallas valida que el servidor TCP este disponible.
 */
public class App extends Application {

    private boolean exitReleaseHandled;

    @Override
    public void start(Stage stage) throws IOException {
        if (!promptServerConnection(stage)) {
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
            getTcpClient().releaseActiveReservationOnExit(username);
            AppContext.getInstance().delete("currentUser");
        }
    }

    private boolean promptServerConnection(Stage owner) {
        while (true) {
            Optional<ConnectionDialogResult> result = showConnectionDialog(owner);
            if (result.isEmpty()) {
                return false;
            }

            ConnectionDialogResult connection = result.get();
            TcpConnectionSettings.configureClientConnection(connection.host(), connection.port());

            if (getTcpClient().isServerReachable()) {
                return true;
            }

            showServerUnavailableMessage();
        }
    }

    private Optional<ConnectionDialogResult> showConnectionDialog(Stage owner) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Conexion al servidor");
        dialog.setHeaderText("Ingrese la IP y el puerto del servidor TCP.");
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null && owner.getScene() != null) {
            dialog.initOwner(owner);
        }

        ButtonType connectButtonType = new ButtonType("Conectar", ButtonType.OK.getButtonData());
        dialog.getDialogPane().getButtonTypes().addAll(connectButtonType, ButtonType.CANCEL);

        TextField hostField = new TextField(TcpConnectionSettings.resolveClientHost());
        TextField portField = new TextField(String.valueOf(TcpConnectionSettings.resolvePort()));

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(12);
        grid.add(new Label("IP o host:"), 0, 0);
        grid.add(hostField, 1, 0);
        grid.add(new Label("Puerto:"), 0, 1);
        grid.add(portField, 1, 1);

        dialog.getDialogPane().setContent(grid);

        Optional<ButtonType> buttonResult = dialog.showAndWait();
        if (buttonResult.isEmpty() || buttonResult.get().getButtonData() != ButtonType.OK.getButtonData()) {
            return Optional.empty();
        }

        String host = hostField.getText() == null ? "" : hostField.getText().trim();
        String portText = portField.getText() == null ? "" : portField.getText().trim();

        if (host.isBlank()) {
            showValidationMessage("Debe ingresar una IP o un host.");
            return showConnectionDialog(owner);
        }

        try {
            int port = Integer.parseInt(portText);
            if (port <= 0) {
                throw new NumberFormatException();
            }
            return Optional.of(new ConnectionDialogResult(host, port));
        } catch (NumberFormatException ex) {
            showValidationMessage("Debe ingresar un puerto valido mayor que cero.");
            return showConnectionDialog(owner);
        }
    }

    private void showServerUnavailableMessage() {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Servidor no disponible");
        alert.setHeaderText("No fue posible conectar con el servidor TCP.");
        alert.setContentText("Verifique que el servidor este activo y que la direccion sea correcta. "
                + "Host configurado: " + getTcpClient().getHost()
                + " | Puerto: " + getTcpClient().getPort());
        alert.showAndWait();
    }

    private void showValidationMessage(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("Conexion al servidor");
        alert.setHeaderText("Datos incompletos o invalidos.");
        alert.setContentText(message);
        alert.showAndWait();
    }

    private ConcertBookingClient getTcpClient() {
        return ConcertBookingClient.getInstance();
    }

    private record ConnectionDialogResult(String host, int port) {
    }
}
