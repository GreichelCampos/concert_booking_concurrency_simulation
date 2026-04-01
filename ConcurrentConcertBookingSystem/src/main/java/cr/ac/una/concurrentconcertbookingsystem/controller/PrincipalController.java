package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;

public class PrincipalController extends Controller implements Initializable {

    @FXML
    private Button btnHome;
    @FXML
    private Button btnReserve;
    private Button btnBitacoraEvento;
    @FXML
    private Button btnEventLog;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public void initialize() {
        setActiveMenuButton(btnHome);
    }

    private void setActiveMenuButton(Button activeButton) {
        clearMenuButtonStyles();

        if (activeButton != null) {
            activeButton.getStyleClass().remove("menu-button");
            if (!activeButton.getStyleClass().contains("menu-button-active")) {
                activeButton.getStyleClass().add("menu-button-active");
            }
        }
    }

    private void clearMenuButtonStyles() {
        resetButtonStyle(btnHome);
        resetButtonStyle(btnReserve);
        resetButtonStyle(btnEventLog);
    }

    private void resetButtonStyle(Button button) {
        if (button != null) {
            button.getStyleClass().remove("menu-button-active");
            if (!button.getStyleClass().contains("menu-button")) {
                button.getStyleClass().add("menu-button");
            }
        }
    }

    @FXML
    private void onActionBtnHome(ActionEvent event) {
        setActiveMenuButton(btnHome);
        FlowController.getInstance().goMain();
    }

    @FXML
    private void onActionBtnReserve(ActionEvent event) {
        setActiveMenuButton(btnReserve);
        //FlowController.getInstance().goView("ReserveEventView");
    }

    @FXML
    private void onActionBtnEventLog(ActionEvent event) {
        setActiveMenuButton(btnBitacoraEvento);
        FlowController.getInstance().goView("EventLogView");
    }

}