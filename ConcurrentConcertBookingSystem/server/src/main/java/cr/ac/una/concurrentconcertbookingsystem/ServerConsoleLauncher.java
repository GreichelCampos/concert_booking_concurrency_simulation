package cr.ac.una.concurrentconcertbookingsystem;

import cr.ac.una.concurrentconcertbookingsystem.network.ConcertBookingServer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Launcher de consola para ejecutar el servidor sin JavaFX.
 * Sirve para despliegue remoto o pruebas en equipos sin interfaz grafica.
 */
public final class ServerConsoleLauncher {

    private static final String INTERACTIVE_FLAG = "--interactive";
    private static final String HELP_FLAG = "--help";

    private ServerConsoleLauncher() {
    }

    public static void main(String[] args) {
        if (containsFlag(args, HELP_FLAG)) {
            printUsage();
            return;
        }

        ConcertBookingServer server = ConcertBookingServer.getInstance();
        AtomicBoolean stopExecuted = new AtomicBoolean(false);
        CountDownLatch shutdownLatch = new CountDownLatch(1);
        boolean interactiveMode = containsFlag(args, INTERACTIVE_FLAG);

        try {
            server.start();
        } catch (IllegalStateException ex) {
            System.err.println("[SERVER-CONSOLE] No fue posible iniciar el servidor TCP.");
            System.err.println("[SERVER-CONSOLE] Detalle: " + ex.getMessage());
            return;
        }

        if (!server.isEmbeddedServerStarted()) {
            System.out.println("[SERVER-CONSOLE] Ya existe un servidor activo en "
                    + server.getHost() + ":" + server.getPort() + ".");
            return;
        }

        Runtime.getRuntime().addShutdownHook(new Thread(
                () -> stopServer(server, stopExecuted, shutdownLatch, "senal del sistema"),
                "concert-booking-server-console-shutdown"
        ));

        printStartupBanner(server, interactiveMode);

        if (interactiveMode) {
            runInteractiveLoop(server, stopExecuted, shutdownLatch);
            return;
        }

        waitUntilShutdown(shutdownLatch, server, stopExecuted);
    }

    private static void runInteractiveLoop(ConcertBookingServer server,
            AtomicBoolean stopExecuted,
            CountDownLatch shutdownLatch) {
        System.out.println("[SERVER-CONSOLE] Modo interactivo activo. Escriba `exit`, `quit` o `stop` para cerrar.");

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in))) {
            while (true) {
                String line = reader.readLine();

                if (line == null) {
                    System.out.println("[SERVER-CONSOLE] La entrada estandar se cerro. El servidor seguira activo hasta recibir Ctrl+C.");
                    waitUntilShutdown(shutdownLatch, server, stopExecuted);
                    return;
                }

                String command = line.trim().toLowerCase(Locale.ROOT);
                if (command.isEmpty()) {
                    continue;
                }

                if ("exit".equals(command) || "quit".equals(command) || "stop".equals(command)) {
                    stopServer(server, stopExecuted, shutdownLatch, "comando de consola");
                    return;
                }

                System.out.println("[SERVER-CONSOLE] Comando no reconocido: " + line.trim());
                System.out.println("[SERVER-CONSOLE] Use `exit`, `quit` o `stop` para cerrar el servidor.");
            }
        } catch (IOException ex) {
            System.err.println("[SERVER-CONSOLE] Error leyendo la consola: " + ex.getMessage());
            waitUntilShutdown(shutdownLatch, server, stopExecuted);
        }
    }

    private static void waitUntilShutdown(CountDownLatch shutdownLatch,
            ConcertBookingServer server,
            AtomicBoolean stopExecuted) {
        try {
            shutdownLatch.await();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            stopServer(server, stopExecuted, shutdownLatch, "interrupcion del hilo principal");
        }
    }

    private static void stopServer(ConcertBookingServer server,
            AtomicBoolean stopExecuted,
            CountDownLatch shutdownLatch,
            String reason) {
        if (!stopExecuted.compareAndSet(false, true)) {
            shutdownLatch.countDown();
            return;
        }

        System.out.println("[SERVER-CONSOLE] Deteniendo servidor por " + reason + "...");
        try {
            server.stop();
            System.out.println("[SERVER-CONSOLE] Servidor detenido correctamente.");
        } catch (RuntimeException ex) {
            System.err.println("[SERVER-CONSOLE] Ocurrio un error al detener el servidor: " + ex.getMessage());
        } finally {
            shutdownLatch.countDown();
        }
    }

    private static boolean containsFlag(String[] args, String expectedFlag) {
        if (args == null || args.length == 0) {
            return false;
        }

        for (String arg : args) {
            if (expectedFlag.equalsIgnoreCase(arg)) {
                return true;
            }
        }
        return false;
    }

    private static void printStartupBanner(ConcertBookingServer server, boolean interactiveMode) {
        System.out.println("[SERVER-CONSOLE] Servidor TCP activo.");
        System.out.println("[SERVER-CONSOLE] Escuchando en " + server.getHost() + ":" + server.getPort());
        System.out.println("[SERVER-CONSOLE] Los clientes remotos deben usar la IP del equipo servidor.");
        if (interactiveMode) {
            System.out.println("[SERVER-CONSOLE] Puede detenerlo escribiendo `exit`, `quit` o `stop`.");
        } else {
            System.out.println("[SERVER-CONSOLE] Puede detenerlo con Ctrl+C.");
            System.out.println("[SERVER-CONSOLE] Si desea consola interactiva, ejecutelo con " + INTERACTIVE_FLAG + ".");
        }
    }

    private static void printUsage() {
        System.out.println("Uso: java ... cr.ac.una.concurrentconcertbookingsystem.ServerConsoleLauncher [opciones]");
        System.out.println("Opciones:");
        System.out.println("  --interactive  Permite detener el servidor escribiendo exit, quit o stop.");
        System.out.println("  --help         Muestra esta ayuda.");
    }
}
