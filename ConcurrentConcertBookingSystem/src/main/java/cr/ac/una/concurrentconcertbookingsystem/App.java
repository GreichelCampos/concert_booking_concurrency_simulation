package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import cr.ac.una.concurrentconcertbookingsystem.util.FlowController;
import java.io.IOException;
import javafx.application.Application;
import javafx.stage.Stage;

public class App extends Application {

    private final ConcertBookingServer tcpServer = ConcertBookingServer.getInstance();

    @Override
    public void start(Stage stage) throws IOException {
        tcpServer.start();
        FlowController.getInstance().InitializeFlow(stage, null);
        FlowController.getInstance().goViewOnMainStage("IntroView");
    }

    @Override
    public void stop() {
        tcpServer.stop();
    }
}
