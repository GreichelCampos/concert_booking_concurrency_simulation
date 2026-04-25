package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.image.ImageView;
import javafx.scene.layout.AnchorPane;
import javafx.stage.Stage;

/**
 * Pantalla inicial del cliente.
 * Ajusta el fondo al tamano de la ventana y abre el login como modal.
 */
public class IntroController extends Controller implements Initializable {

    @FXML
    private AnchorPane rootPane;
    @FXML
    private ImageView backgroundImageView;
    @FXML
    private Button startPurchaseButton;
    @FXML
    private Button exitButton;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        Platform.runLater(this::configureResponsiveBackground);
    }

    @Override
    public void initialize() {
        Platform.runLater(this::configureResponsiveBackground);
    }

    @FXML
    private void handleStartPurchase(ActionEvent event) {
        Stage parentStage = (Stage) startPurchaseButton.getScene().getWindow();
        FlowController.getInstance().limpiarLoader("LoginView");
        FlowController.getInstance().goViewInWindowModal("LoginView", parentStage, false);
    }

    @FXML
    private void handleExit(ActionEvent event) {
        Platform.exit();
    }

    private void configureResponsiveBackground() {
        if (rootPane == null || backgroundImageView == null) {
            return;
        }

        backgroundImageView.fitWidthProperty().unbind();
        backgroundImageView.fitHeightProperty().unbind();
        backgroundImageView.fitWidthProperty().bind(rootPane.widthProperty());
        backgroundImageView.fitHeightProperty().bind(rootPane.heightProperty());
    }
}
