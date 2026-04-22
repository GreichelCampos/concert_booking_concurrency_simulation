package cr.ac.una.concurrentconcertbookingsystem.util;

import javafx.beans.property.ObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;

/**
 * Utilidades para enlazar controles JavaFX con propiedades del modelo.
 */
public final class BindingUtils {

    private static ChangeListener<Toggle> changeListener = (ObservableValue<? extends Toggle> observable,
            Toggle oldValue, Toggle newValue) -> {
    };

    private BindingUtils() {
    }

    @SuppressWarnings("unchecked")
    public static <T> void bindToggleGroupToProperty(final ToggleGroup toggleGroup, final ObjectProperty<T> property) {
        // Verifica que cada toggle tenga un valor asociado.
        toggleGroup.getToggles().forEach(toggle -> {
            if (toggle.getUserData() == null) {
                throw new IllegalArgumentException("The ToggleGroup contains at least one Toggle without user data!");
            }
        });

        // Marca la opcion que coincide con el valor actual.
        for (Toggle toggle : toggleGroup.getToggles()) {
            if (property.getValue() != null && property.getValue().equals(toggle.getUserData())) {
                toggleGroup.selectToggle(toggle);
                break;
            }
        }

        // Actualiza la propiedad cuando cambia la seleccion.
        changeListener = (ObservableValue<? extends Toggle> observable, Toggle oldValue, Toggle newValue) -> {
            property.setValue((T) newValue.getUserData());
        };
        toggleGroup.selectedToggleProperty().addListener(changeListener);
    }

    public static <T> void unbindToggleGroupToProperty(final ToggleGroup toggleGroup, final ObjectProperty<T> property) {
        toggleGroup.selectedToggleProperty().removeListener(changeListener);
    }
}
