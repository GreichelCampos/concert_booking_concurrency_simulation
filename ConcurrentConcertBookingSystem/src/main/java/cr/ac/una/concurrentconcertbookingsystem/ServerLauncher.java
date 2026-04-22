package cr.ac.una.concurrentconcertbookingsystem;

import javafx.application.Application;

public final class ServerLauncher {

    private ServerLauncher() {
    }

    public static void main(String[] args) {
        // Este launcher abre la app del servidor.
        Application.launch(ServerApp.class, args);
    }
}
