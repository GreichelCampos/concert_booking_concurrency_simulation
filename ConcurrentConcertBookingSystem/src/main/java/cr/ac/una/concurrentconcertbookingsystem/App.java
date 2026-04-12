package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import javafx.application.Application;
import javafx.stage.Stage;
import java.io.IOException;
/**
 *
 * @author Greichel Campos
 */

public class App extends Application {

    @Override
    public void start(Stage stage) throws IOException {
        FlowController.getInstance().InitializeFlow(stage, null);
        FlowController.getInstance().goViewOnMainStage("IntroView");
    }
}
