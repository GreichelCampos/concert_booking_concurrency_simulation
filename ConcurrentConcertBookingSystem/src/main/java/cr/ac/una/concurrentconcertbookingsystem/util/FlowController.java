package cr.ac.una.concurrentconcertbookingsystem.util;

import cr.ac.una.concurrentconcertbookingsystem.App;
import java.io.IOException;
import java.util.HashMap;
import java.util.ResourceBundle;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.effect.Effect;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import cr.ac.una.concurrentconcertbookingsystem.controller.Controller;
import io.github.palexdev.materialfx.css.themes.MFXThemeManager;
import io.github.palexdev.materialfx.css.themes.Themes;
import javafx.scene.layout.AnchorPane;
import javafx.stage.StageStyle;
import javafx.stage.Screen;
import javafx.geometry.Rectangle2D;

/**
 *
 * @author ccarranza
 */
public class FlowController {

    private static FlowController INSTANCE = null;
    private static Stage mainStage;
    private static ResourceBundle idioma;
    private static HashMap<String, FXMLLoader> loaders = new HashMap<>();// import cr.ac.una.managepro.model.AdministratorDto;

    private FlowController() {
    }

    private static void createInstance() {
        if (INSTANCE == null) {
            synchronized (FlowController.class) {
                if (INSTANCE == null) {
                    INSTANCE = new FlowController();
                }
            }
        }
    }

    public static FlowController getInstance() {
        if (INSTANCE == null) {
            createInstance();
        }
        return INSTANCE;
    }

    @Override
    public Object clone() throws CloneNotSupportedException {
        throw new CloneNotSupportedException();
    }

    public void InitializeFlow(Stage stage, ResourceBundle idioma) {
        getInstance();
        this.mainStage = stage;
        this.idioma = idioma;
    }

private FXMLLoader getLoader(String name) {
    FXMLLoader loader = loaders.get(name);
    if (loader == null) {
        synchronized (FlowController.class) {
            if (loader == null) {
                try {
                    loader = new FXMLLoader(App.class.getResource("view/" + name + ".fxml"), this.idioma);
                    loader.load();
                    loaders.put(name, loader);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    loader = null;
                }
            }
        }
    }
    return loader;
}

public void goMain() {
    try {
        this.mainStage.setScene(new Scene(FXMLLoader.load(App.class.getResource("view/PrincipalView.fxml"), this.idioma)));
        MFXThemeManager.addOn(this.mainStage.getScene(), Themes.DEFAULT, Themes.LEGACY);
        configureMainStage();
        this.mainStage.show();
    } catch (IOException ex) {
        ex.printStackTrace();
    }
}

    public void goViewOnMainStage(String viewName) {
        try {
            FXMLLoader loader = new FXMLLoader(App.class.getResource("view/" + viewName + ".fxml"), this.idioma);
            Parent root = loader.load();
            Controller controller = loader.getController();
            controller.setStage(this.mainStage);
            controller.initialize();
            this.mainStage.setScene(new Scene(root));
            MFXThemeManager.addOn(this.mainStage.getScene(), Themes.DEFAULT, Themes.LEGACY);
            configureMainStage();
            this.mainStage.show();
        } catch (IOException ex) {
            ex.printStackTrace();
        }
    }

    public void goView(String viewName) {
        goView(viewName, "Center", null);
    }

    public void goView(String viewName, String accion) {
        goView(viewName, "Center", accion);
    }

public void goView(String viewName, String location, String accion) {
    FXMLLoader loader = getLoader(viewName);

    if (loader == null) {
        System.out.println("No se pudo cargar la vista: " + viewName);
        return;
    }

    Controller controller = loader.getController();
    controller.setAction(accion);
    controller.initialize();

    Stage stage = controller.getStage();
    if (stage == null) {
        stage = this.mainStage;
        controller.setStage(stage);
    }

    switch (location) {
        case "Center":
            AnchorPane root = (AnchorPane) stage.getScene().getRoot();
            BorderPane borderPane = (BorderPane) root.getChildren().get(0);
            VBox vBox = (VBox) borderPane.getCenter();
            vBox.getChildren().clear();
            vBox.getChildren().add(loader.getRoot());
            break;
        case "Top":
            break;
        case "Bottom":
            break;
        case "Right":
            break;
        case "Left":
            break;
        default:
            break;
    }
}

    public void goViewInStage(String viewName, Stage stage) {
        FXMLLoader loader = getLoader(viewName);
        Controller controller = loader.getController();
        controller.setStage(stage);
        stage.getScene().setRoot(loader.getRoot());
        MFXThemeManager.addOn(stage.getScene(), Themes.DEFAULT, Themes.LEGACY);

    }

    public void goViewInWindow(String viewName) {
        FXMLLoader loader = getLoader(viewName);
        Controller controller = loader.getController();
        controller.initialize();
        Stage stage = new Stage();
        stage.getIcons().add(new Image(getClass().getResource("/cr/ac/una/concurrentconcertbookingsystem/resources/LogoUNArojo.png").toExternalForm()));
        stage.setTitle(controller.getViewName());
        stage.setOnHidden((WindowEvent event) -> {
            controller.getStage().getScene().setRoot(new Pane());
            controller.setStage(null);
        });
        controller.setStage(stage);
        Parent root = loader.getRoot();
        Scene scene = new Scene(root);
        MFXThemeManager.addOn(scene, Themes.DEFAULT, Themes.LEGACY);
        stage.setScene(scene);
        stage.centerOnScreen();
        stage.show();
    }

    public void goViewInWindowModal(String viewName, Stage parentStage, Boolean resizable) {
        FXMLLoader loader = getLoader(viewName);
        Controller controller = loader.getController();
        controller.initialize();
        Stage stage = new Stage();
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.getIcons().add(new Image(getClass().getResource("/cr/ac/una/concurrentconcertbookingsystem/resources/LogoUNArojo.png").toExternalForm()));
        stage.setTitle(controller.getViewName());
        stage.setResizable(resizable);
        Parent parentRoot = parentStage.getScene() == null ? null : parentStage.getScene().getRoot();
        Effect previousEffect = parentRoot == null ? null : parentRoot.getEffect();
        if (parentRoot != null) {
            parentRoot.setEffect(new GaussianBlur(22));
        }
        stage.setOnHidden((WindowEvent event) -> {
            if (parentRoot != null) {
                parentRoot.setEffect(previousEffect);
            }
            controller.getStage().getScene().setRoot(new Pane());
            controller.setStage(null);
        });
        controller.setStage(stage);
        Parent root = loader.getRoot();
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);

        if (parentStage.getScene() != null) {
            scene.getStylesheets().addAll(parentStage.getScene().getStylesheets());
        }

        MFXThemeManager.addOn(scene, Themes.DEFAULT, Themes.LEGACY);

        stage.setScene(scene);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.initOwner(parentStage);
        stage.centerOnScreen();
        stage.showAndWait();

    }

    public void goViewInWindowModalWithAction(String viewName, Stage parentStage, Boolean resizable, String accion) {
        FXMLLoader loader = getLoader(viewName);
        Controller controller = loader.getController();
        controller.setAction(accion);
        controller.initialize();
        Stage stage = new Stage();
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.getIcons().add(new Image(getClass().getResource("/cr/ac/una/concurrentconcertbookingsystem/resources/LogoUNArojo.png").toExternalForm()));
        stage.setTitle(controller.getViewName());
        stage.setResizable(resizable);
        Parent parentRoot = parentStage.getScene() == null ? null : parentStage.getScene().getRoot();
        Effect previousEffect = parentRoot == null ? null : parentRoot.getEffect();
        if (parentRoot != null) {
            parentRoot.setEffect(new GaussianBlur(22));
        }
        stage.setOnHidden((WindowEvent event) -> {
            if (parentRoot != null) {
                parentRoot.setEffect(previousEffect);
            }
            controller.getStage().getScene().setRoot(new Pane());
            controller.setStage(null);
        });
        controller.setStage(stage);
        Parent root = loader.getRoot();
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);

        if (parentStage.getScene() != null) {
            scene.getStylesheets().addAll(parentStage.getScene().getStylesheets());
        }

        MFXThemeManager.addOn(scene, Themes.DEFAULT, Themes.LEGACY);

        stage.setScene(scene);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.initOwner(parentStage);
        stage.centerOnScreen();
        stage.showAndWait();

    }

    public Controller getController(String viewName) {
        return getLoader(viewName).getController();
    }

    public void limpiarLoader(String view) {
        this.loaders.remove(view);
    }

    public static void setIdioma(ResourceBundle idioma) {
        FlowController.idioma = idioma;
    }

    public void initialize() {
        this.loaders.clear();
    }

    public void salir() {
        this.mainStage.close();
    }

    private void configureMainStage() {
        Rectangle2D visualBounds = Screen.getPrimary().getVisualBounds();
        this.mainStage.setMinWidth(1100);
        this.mainStage.setMinHeight(720);
        this.mainStage.setX(visualBounds.getMinX());
        this.mainStage.setY(visualBounds.getMinY());
        this.mainStage.setWidth(visualBounds.getWidth());
        this.mainStage.setHeight(visualBounds.getHeight());
        this.mainStage.setMaximized(true);
    }
}
