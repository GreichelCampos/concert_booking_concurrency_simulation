package cr.ac.una.concurrentconcertbookingsystem.controller;

import javafx.scene.control.Control;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

/**
 * Clase base para los controladores JavaFX del proyecto.
 * Guarda la ventana actual y una accion opcional para pasar datos simples
 * entre vistas.
 */
public abstract class Controller {

    Stage stage;
    private String action;
    private String viewName;

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public void setStage(Stage stage) {
        this.stage = stage;
    }

    public Stage getStage() {
        return stage;
    }

    public String getViewName() {
        return viewName;
    }

    public void setNombreVista(String viewName) {
        this.viewName = viewName;
    }

    public void sendTabEvent(KeyEvent event) {
        event.consume();
        KeyEvent keyEvent = new KeyEvent(KeyEvent.KEY_PRESSED, null, null, KeyCode.TAB, false, false, false, false);
        ((Control) event.getSource()).fireEvent(keyEvent);
    }

    public abstract void initialize();

}
