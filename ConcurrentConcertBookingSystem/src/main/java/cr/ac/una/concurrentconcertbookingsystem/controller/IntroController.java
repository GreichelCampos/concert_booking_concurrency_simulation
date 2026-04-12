package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.stage.Stage;

public class IntroController extends Controller implements Initializable {

    @FXML
    private Button startPurchaseButton;
    @FXML
    private Button exitButton;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public void initialize() {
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
}
