package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.User;
import cr.ac.una.concurrentconcertbookingsystem.service.LogFileService;
import cr.ac.una.concurrentconcertbookingsystem.service.UserFileService;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.Optional;
import java.util.ResourceBundle;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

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
    @FXML
    private TextField usernameField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private Label userStatusLabel;
    private final UserFileService userFileService = new UserFileService();
    private final LogFileService logFileService = new LogFileService();

    /**
     * Initializes the controller class.
     */
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        usernameField.textProperty().addListener((observable, oldValue, newValue) -> updateAuthMode(newValue));
        updateAuthMode(usernameField.getText());
    }

    @FXML
    private void handleStart(ActionEvent event) {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText().trim();

        if (username.isBlank() || password.isBlank()) {
            showMessage(Alert.AlertType.WARNING, "Login", "Debe ingresar usuario y contrase\u00f1a.");
            return;
        }

        try {
            Optional<User> existingUser = userFileService.findByUsername(username);

            if (existingUser.isPresent()) {
                if (!existingUser.get().getPassword().equals(password)) {
                    logFileService.appendLog("Intento fallido de inicio de sesión para el usuario " + username + ".");
                    showMessage(Alert.AlertType.ERROR, "Login", "La contrase\u00f1a no coincide con el usuario ingresado.");
                    return;
                }
            } else {
                userFileService.registerUser(username, password);
                logFileService.appendLog("Se registró un nuevo usuario: " + username + ".");
                showMessage(Alert.AlertType.INFORMATION, "Registro", "Usuario registrado correctamente.");
            }

            AppContext.getInstance().set("currentUser", username);
            logFileService.appendLog("El usuario " + username + " ingresó al sistema.");
        } catch (IllegalStateException ex) {
            logFileService.appendLog("Ocurrió un error en el acceso al sistema: " + ex.getMessage());
            showMessage(Alert.AlertType.ERROR, "Login", ex.getMessage());
            return;
        }

        FlowController.getInstance().limpiarLoader("PrincipalView");
        FlowController.getInstance().goMain();
        if (getStage() != null) {
            getStage().close();
        }
    }

    @FXML
    private void handleExit(ActionEvent event) {
        Platform.exit();
    }

    @Override
    public void initialize() {
    }

    private void updateAuthMode(String usernameValue) {
        String username = usernameValue == null ? "" : usernameValue.trim();

        if (username.isBlank()) {
            startButton.setText("Iniciar sesi\u00f3n");
            userStatusLabel.setText("");
            userStatusLabel.setVisible(false);
            userStatusLabel.setManaged(false);
            return;
        }

        boolean exists = userFileService.findByUsername(username).isPresent();
        if (exists) {
            startButton.setText("Iniciar sesi\u00f3n");
            userStatusLabel.setText("Usuario encontrado. Ingresa tu contrase\u00f1a para continuar.");
            userStatusLabel.getStyleClass().setAll("login-user-status", "login-user-status-existing");
        } else {
            startButton.setText("Crear sesi\u00f3n");
            userStatusLabel.setText("Este usuario no est\u00e1 registrado. Si contin\u00faas, se crear\u00e1 una cuenta nueva.");
            userStatusLabel.getStyleClass().setAll("login-user-status", "login-user-status-new");
        }

        userStatusLabel.setVisible(true);
        userStatusLabel.setManaged(true);
    }

    private void showMessage(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        if (getStage() != null) {
            alert.initOwner(getStage());
        }
        alert.showAndWait();
    }
    
}
