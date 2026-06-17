package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.reflect.TypeToken;
import cr.ac.una.concurrentconcertbookingsystem.model.Seat;
import cr.ac.una.concurrentconcertbookingsystem.model.SeatStatus;
import cr.ac.una.concurrentconcertbookingsystem.model.Zone;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.List;

/**
 * Servicio encargado de cargar y guardar las zonas del concierto.
 * Si los archivos no existen, crea datos iniciales para poder ejecutar el
 * proyecto sin preparar JSON manualmente.
 */
public class ZoneFileService {

    private static final Type ZONE_TYPE = new TypeToken<Zone>() {
    }.getType();
    private static final Path DATA_DIRECTORY = AppDataPaths.dataDirectory();
    private static final Path VIP_FILE = AppDataPaths.dataFile("vip.json");
    private static final Path PREFERENTIAL_FILE = AppDataPaths.dataFile("preferencial.json");
    private static final Path BASIC_FILE = AppDataPaths.dataFile("general.json");

    private final File file = new File();

    public ZoneFileService() {
        ensureFileExists();
    }

    public void saveZone(Zone zone) {
        Path filePath = getZoneFile(zone.getName());
        file.save(filePath, zone.copySnapshot(), ZONE_TYPE);
    }

    public List<Zone> getZones() {
        ensureFileExists();
        return Arrays.asList(
                readZone(VIP_FILE),
                readZone(PREFERENTIAL_FILE),
                readZone(BASIC_FILE)
        );
    }

    public String buildZoneFilesSignature() {
        ensureFileExists();
        return buildFileSignature(VIP_FILE)
                + '|'
                + buildFileSignature(PREFERENTIAL_FILE)
                + '|'
                + buildFileSignature(BASIC_FILE);
    }

    private Path getZoneFile(String zoneName) {
        String normalizedZoneName = zoneName.toUpperCase();
        switch (normalizedZoneName) {
            case "VIP":
                return VIP_FILE;
            case "PREFERENCIAL":
                return PREFERENTIAL_FILE;
            case "BASICA":
            case "GENERAL":
                return BASIC_FILE;
            default:
                throw new IllegalArgumentException("Zona no valida: " + zoneName);
        }
    }

    private void ensureFileExists() {
        try {
            Files.createDirectories(DATA_DIRECTORY);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("No se pudo preparar la carpeta de datos del servidor.", ex);
        }

        ensureZoneFile(VIP_FILE, "VIP", 5, 10);
        ensureZoneFile(PREFERENTIAL_FILE, "Preferencial", 10, 15);
        ensureZoneFile(BASIC_FILE, "General", 20, 20);
    }

    private void ensureZoneFile(Path path, String zoneName, int rows, int columns) {
        Zone defaultZone = new Zone(zoneName, createSeatMatrix(rows, columns));

        // Si el archivo esta vacio o danado se restaura la zona base para que
        // la aplicacion pueda iniciar de forma controlada.
        if (!file.exists(path)) {
            file.save(path, defaultZone, ZONE_TYPE);
            return;
        }

        Zone existingZone = file.read(path, ZONE_TYPE);
        if (existingZone == null || existingZone.getSeatMatrix() == null || existingZone.getTotalSeats() == 0) {
            file.save(path, defaultZone, ZONE_TYPE);
        }
    }

    private Zone readZone(Path path) {
        Zone zone = file.read(path, ZONE_TYPE);
        if (zone == null) {
            throw new IllegalStateException("No se pudo leer la zona desde el archivo: " + path.getFileName());
        }

        zone.initializeConcurrencyControl();
        zone.rebuildAvailabilitySemaphore();
        return zone;
    }

    private String buildFileSignature(Path path) {
        try {
            FileTime lastModified = Files.getLastModifiedTime(path);
            long size = Files.size(path);
            return path.getFileName() + ":" + lastModified.toMillis() + ":" + size;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("No se pudo leer la firma del archivo: " + path.getFileName(), ex);
        }
    }

    private Seat[][] createSeatMatrix(int rows, int columns) {
        Seat[][] matrix = new Seat[rows][columns];

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                matrix[row][column] = new Seat(row, column, SeatStatus.AVAILABLE);
            }
        }

        return matrix;
    }
}
