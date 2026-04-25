package cr.ac.una.concurrentconcertbookingsystem.service;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Resuelve la carpeta de datos del servidor tanto en desarrollo como cuando
 * la app se ejecuta empaquetada fuera de NetBeans.
 */
public final class AppDataPaths {

    private static final String DATA_DIR_PROPERTY = "concert.data.dir";
    private static final String DATA_DIR_ENV = "CONCERT_DATA_DIR";
    private static final Path DEFAULT_RELATIVE_DATA_DIR = Paths.get("data");

    private AppDataPaths() {
    }

    public static Path dataDirectory() {
        String configuredPath = System.getProperty(DATA_DIR_PROPERTY);
        if (configuredPath == null || configuredPath.isBlank()) {
            configuredPath = System.getenv(DATA_DIR_ENV);
        }

        if (configuredPath != null && !configuredPath.isBlank()) {
            return Paths.get(configuredPath).toAbsolutePath().normalize();
        }

        Path workingDirectoryCandidate = DEFAULT_RELATIVE_DATA_DIR.toAbsolutePath().normalize();
        if (java.nio.file.Files.exists(workingDirectoryCandidate)) {
            return workingDirectoryCandidate;
        }

        Path applicationDirectory = resolveApplicationDirectory();
        Path[] candidates = new Path[]{
            applicationDirectory.resolve("data"),
            applicationDirectory.resolveSibling("data"),
            applicationDirectory.getParent() == null ? null : applicationDirectory.getParent().resolve("data")
        };

        for (Path candidate : candidates) {
            if (candidate != null && java.nio.file.Files.exists(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }

        Path fallbackBase = applicationDirectory.getParent() == null
                ? applicationDirectory
                : applicationDirectory.getParent();
        return fallbackBase.resolve("data").toAbsolutePath().normalize();
    }

    public static Path dataFile(String filename) {
        return dataDirectory().resolve(filename);
    }

    private static Path resolveApplicationDirectory() {
        try {
            Path source = Paths.get(AppDataPaths.class.getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
            return source.toFile().isDirectory() ? source : source.getParent();
        } catch (URISyntaxException | NullPointerException ex) {
            return Paths.get("").toAbsolutePath().normalize();
        }
    }
}
