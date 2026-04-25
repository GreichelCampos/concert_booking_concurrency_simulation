package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.reflect.TypeToken;
import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Bitacora compartida del sistema.
 * Usa un lock para que los mensajes de varios hilos se guarden completos y en
 * el orden en que entran al registro.
 */
public class ConcurrentLog {

    private static final Path LOG_FILE = AppDataPaths.dataFile("log.json");
    private static final Type LOG_LIST_TYPE = new TypeToken<List<LogEntry>>() {
    }.getType();
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final ConcurrentLog INSTANCE = new ConcurrentLog(true);

    private final File file = new File();
    private final ReentrantLock logLock = new ReentrantLock(true);
    private final boolean persistent;
    private final List<LogEntry> inMemoryEntries = new ArrayList<>();

    public static ConcurrentLog getInstance() {
        return INSTANCE;
    }

    public static ConcurrentLog inMemory() {
        return new ConcurrentLog(false);
    }

    private ConcurrentLog(boolean persistent) {
        this.persistent = persistent;
        if (persistent) {
            ensureFileExists();
        }
    }

    public List<LogEntry> getEntries() {
        logLock.lock();
        try {
            if (!persistent) {
                return new ArrayList<>(inMemoryEntries);
            }

            ensureFileExists();
            return new ArrayList<>(file.readList(LOG_FILE, LOG_LIST_TYPE));
        } finally {
            logLock.unlock();
        }
    }

    public List<LogEntry> getEntriesNewestFirst() {
        List<LogEntry> entries = getEntries();
        Collections.reverse(entries);
        return entries;
    }

    public void append(String action) {
        logLock.lock();
        try {
            // Se guarda fecha y hora separadas porque asi se muestran en la
            // tabla de bitacora de la interfaz.
            LocalDateTime now = LocalDateTime.now();
            LogEntry entry = new LogEntry(now.format(DATE_FORMAT), now.format(TIME_FORMAT), action);

            if (!persistent) {
                inMemoryEntries.add(entry);
                return;
            }

            ensureFileExists();
            List<LogEntry> logs = new ArrayList<>(file.readList(LOG_FILE, LOG_LIST_TYPE));
            logs.add(entry);
            file.saveList(LOG_FILE, logs, LOG_LIST_TYPE);
        } finally {
            logLock.unlock();
        }
    }

    private void ensureFileExists() {
        if (!persistent) {
            return;
        }

        try {
            Files.createDirectories(LOG_FILE.getParent());
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("No se pudo preparar el archivo de bitacora.", ex);
        }

        if (!file.exists(LOG_FILE)) {
            file.saveList(LOG_FILE, List.of(), LOG_LIST_TYPE);
        }
    }
}
