package cr.ac.una.concurrentconcertbookingsystem.network;

/**
 * Configuracion simple para la conexion TCP.
 * Permite dejar la fase local funcionando y cambiar a fase distribuida sin
 * tocar el codigo.
 */
public final class TcpConnectionSettings {

    public static final String DEFAULT_CLIENT_HOST = "127.0.0.1";
    public static final String DEFAULT_SERVER_BIND_HOST = "0.0.0.0";
    public static final int DEFAULT_PORT = 5050;
    private static volatile String runtimeClientHostOverride;
    private static volatile Integer runtimePortOverride;

    private TcpConnectionSettings() {
    }

    public static String resolveClientHost() {
        if (runtimeClientHostOverride != null && !runtimeClientHostOverride.isBlank()) {
            return runtimeClientHostOverride;
        }
        return readString("concert.server.host", "CONCERT_SERVER_HOST", DEFAULT_CLIENT_HOST);
    }

    public static String resolveServerBindHost() {
        return readString("concert.server.bindHost", "CONCERT_SERVER_BIND_HOST", DEFAULT_SERVER_BIND_HOST);
    }

    public static int resolvePort() {
        if (runtimePortOverride != null && runtimePortOverride > 0) {
            return runtimePortOverride;
        }
        return readInt("concert.server.port", "CONCERT_SERVER_PORT", DEFAULT_PORT);
    }

    public static void configureClientConnection(String host, int port) {
        runtimeClientHostOverride = host == null || host.isBlank()
                ? DEFAULT_CLIENT_HOST
                : host.trim();
        runtimePortOverride = port > 0 ? port : DEFAULT_PORT;
    }

    private static String readString(String propertyName, String envName, String defaultValue) {
        String propertyValue = System.getProperty(propertyName);
        if (propertyValue != null && !propertyValue.isBlank()) {
            return propertyValue.trim();
        }

        String envValue = System.getenv(envName);
        if (envValue != null && !envValue.isBlank()) {
            return envValue.trim();
        }

        return defaultValue;
    }

    private static int readInt(String propertyName, String envName, int defaultValue) {
        String value = readString(propertyName, envName, String.valueOf(defaultValue));

        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }
}
