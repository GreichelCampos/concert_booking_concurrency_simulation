package cr.ac.una.concurrentconcertbookingsystem;

import javafx.application.Application;

/**
 * Punto de entrada para iniciar solo el servidor TCP.
 * Primero se levanta esta clase y luego se pueden abrir clientes.
 */
public final class ServerLauncher {

    private ServerLauncher() {
    }

    public static void main(String[] args) {
        // Este launcher abre la app del servidor.
        Application.launch(ServerApp.class, args);
    }
}
