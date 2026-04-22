package cr.ac.una.concurrentconcertbookingsystem.util;

import java.util.Optional;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;

/**
 * Ayudante para mostrar alertas con el estilo del proyecto.
 */
public class Mensaje {

    public void show(AlertType tipo, String titulo, String mensaje) {
        Alert alert = new Alert(tipo);
        alert.setTitle(titulo);
        alert.setHeaderText(null);
        alert.setContentText(mensaje);
        applyStyle(alert);

        alert.show();
    }

    public void showModal(AlertType tipo, String titulo, Window padre, String mensaje) {
        Alert alert = new Alert(tipo);
        alert.setTitle(titulo);
        alert.setHeaderText(null);
        if (padre != null) {
            alert.initOwner(padre);
        }
        alert.setContentText(mensaje);
        applyStyle(alert);
        alert.showAndWait();
    }

    public Boolean showConfirmation(String titulo, Window padre, String mensaje) {
        Alert alert = new Alert(AlertType.CONFIRMATION);
        alert.setTitle(titulo);
        alert.setHeaderText(null);
        if (padre != null) {
            alert.initOwner(padre);
        }
        alert.setContentText(mensaje);
        applyStyle(alert);
        Optional<ButtonType> result = alert.showAndWait();

        return result.isPresent() && result.get() == ButtonType.OK;
    }

    private void applyStyle(Alert alert) {
        var resource = getClass().getResource("/cr/ac/una/concurrentconcertbookingsystem/view/Style.css");
        if (resource != null) {
            alert.getDialogPane().getStylesheets().add(resource.toExternalForm());
        }
    }

}
