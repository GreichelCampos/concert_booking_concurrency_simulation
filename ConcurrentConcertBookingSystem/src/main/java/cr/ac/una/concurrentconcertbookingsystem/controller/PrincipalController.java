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
    private Button btnPrincipalView;
    @FXML
    private Button btnReservarEvento;
    @FXML
    private Button btnBitacoraEvento;
    @FXML
    private Button btnHeroReservar;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
    }

    @Override
    public void initialize() {
        setActiveMenuButton(btnPrincipalView);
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
        resetButtonStyle(btnPrincipalView);
        resetButtonStyle(btnReservarEvento);
        resetButtonStyle(btnBitacoraEvento);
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
    private void onActionBtnPrincipalView(ActionEvent event) {
        setActiveMenuButton(btnPrincipalView);
        FlowController.getInstance().goMain();
    }

    @FXML
    private void onActionBtnReservarEvento(ActionEvent event) {
        setActiveMenuButton(btnReservarEvento);
        //FlowController.getInstance().goView("ReserveEventView");
    }

    @FXML
    private void onActionBtnBitacoraEvento(ActionEvent event) {
        setActiveMenuButton(btnBitacoraEvento);
        FlowController.getInstance().goView("EventLogView");
    }
}