package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;

/**
 * FXML Controller class
 *
 * @author Massiel Valverde
 */
public class LoginController extends Controller implements Initializable {

    @FXML
    private Button startButton;
    @FXML
    private Button exitButton;

    /**
     * Initializes the controller class.
     */
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // TODO
    }    

    @FXML
    private void handleStart(ActionEvent event) {
        FlowController.getInstance().limpiarLoader("PrincipalView");
        FlowController.getInstance().goMain();
    }

    @FXML
    private void handleExit(ActionEvent event) {
    }

    @Override
    public void initialize() {
    }
    
}
