package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.reflect.TypeToken;
import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LogFileService {

    private static final Path LOG_FILE = Paths.get("log.json");
    private static final Type LOG_LIST_TYPE = new TypeToken<List<LogEntry>>() {
    }.getType();
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final File file = new File();

    public LogFileService() {
        ensureFileExists();
    }

    public List<LogEntry> getLogs() {
        ensureFileExists();
        List<LogEntry> logs = new ArrayList<>(file.readList(LOG_FILE, LOG_LIST_TYPE));
        Collections.reverse(logs);
        return logs;
    }

    public void appendLog(String action) {
        ensureFileExists();
        List<LogEntry> logs = new ArrayList<>(file.readList(LOG_FILE, LOG_LIST_TYPE));
        LocalDateTime now = LocalDateTime.now();
        logs.add(new LogEntry(now.format(DATE_FORMAT), now.format(TIME_FORMAT), action));
        file.saveList(LOG_FILE, logs, LOG_LIST_TYPE);
    }

    private void ensureFileExists() {
        if (file.exists(LOG_FILE)) {
            return;
        }

        file.saveList(LOG_FILE, List.of(), LOG_LIST_TYPE);
    }
}
