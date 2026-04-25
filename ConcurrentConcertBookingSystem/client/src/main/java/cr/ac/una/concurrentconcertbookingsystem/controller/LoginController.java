package cr.ac.una.concurrentconcertbookingsystem.controller;

import cr.ac.una.concurrentconcertbookingsystem.model.User;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient;
import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingClient.AuthClientResult;
import cr.ac.una.concurrentconcertbookingsystem.util.AppContext;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.net.URL;
import java.util.ResourceBundle;
import javafx.animation.FadeTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Controlador de autenticacion.
 * Permite iniciar sesion o crear un usuario nuevo usando el mismo formulario.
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
    @FXML
    private VBox loginCard;

    private final ConcertBookingClient tcpClient = ConcertBookingClient.getInstance();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        usernameField.textProperty().addListener((observable, oldValue, newValue) -> updateAuthMode(newValue));
        updateAuthMode(usernameField.getText());
        Platform.runLater(this::playIntroAnimation);
    }

    @FXML
    private void handleStart(ActionEvent event) {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText().trim();

        if (username.isBlank() || password.isBlank()) {
            showMessage(Alert.AlertType.WARNING, "Login", "Debe ingresar usuario y contraseña.");
            return;
        }

        try {
            AuthClientResult authResult = tcpClient.authenticateOrRegister(username, password);
            if (!authResult.successful() || authResult.user() == null) {
                showMessage(Alert.AlertType.ERROR, "Login", authResult.message());
                return;
            }

            User authenticatedUser = authResult.user();
            AppContext.getInstance().set("currentUser", authenticatedUser.getUsername());

            if (authResult.newlyRegistered()) {
                showMessage(Alert.AlertType.INFORMATION, "Registro", authResult.message());
            }
        } catch (IllegalStateException ex) {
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
        Window owner = getStage() == null ? null : getStage().getOwner();
        if (owner != null) {
            getStage().close();
            return;
        }
        Platform.exit();
    }

    @Override
    public void initialize() {
    }

    private void updateAuthMode(String usernameValue) {
        String username = usernameValue == null ? "" : usernameValue.trim();

        if (username.isBlank()) {
            startButton.setText("Iniciar sesión");
            userStatusLabel.setText("");
            userStatusLabel.setVisible(false);
            userStatusLabel.setManaged(false);
            return;
        }

        try {
            // Se consulta al servidor para decidir si el boton funcionara como
            // login o como registro automatico.
            boolean exists = tcpClient.userExists(username);
            if (exists) {
                startButton.setText("Iniciar sesión");
                userStatusLabel.setText("Usuario encontrado. Ingresa tu contraseña para continuar.");
                userStatusLabel.getStyleClass().setAll("login-user-status", "login-user-status-existing");
            } else {
                startButton.setText("Crear sesión");
                userStatusLabel.setText("Este usuario no está registrado. Si continúas, se creará una cuenta nueva.");
                userStatusLabel.getStyleClass().setAll("login-user-status", "login-user-status-new");
            }
        } catch (IllegalStateException ex) {
            startButton.setText("Iniciar sesión");
            userStatusLabel.setText("No fue posible verificar el usuario en el servidor TCP.");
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

    private void playIntroAnimation() {
        if (loginCard == null) {
            return;
        }

        loginCard.setOpacity(0);
        loginCard.setTranslateY(-50);

        FadeTransition fadeTransition = new FadeTransition(Duration.millis(240), loginCard);
        fadeTransition.setFromValue(0);
        fadeTransition.setToValue(1);

        TranslateTransition translateTransition = new TranslateTransition(Duration.millis(300), loginCard);
        translateTransition.setFromY(-50);
        translateTransition.setToY(0);

        fadeTransition.play();
        translateTransition.play();
    }
}
