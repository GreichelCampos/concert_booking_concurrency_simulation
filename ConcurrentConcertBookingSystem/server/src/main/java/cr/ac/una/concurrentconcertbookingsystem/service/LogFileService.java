package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.LogEntry;
import java.util.List;

/**
 * Fachada pequena para consultar y agregar entradas a la bitacora.
 */
public class LogFileService {

    private final ConcurrentLog concurrentLog = ConcurrentLog.getInstance();

    public List<LogEntry> getLogs() {
        return concurrentLog.getEntriesNewestFirst();
    }

    public void appendLog(String action) {
        concurrentLog.append(action);
    }
}
