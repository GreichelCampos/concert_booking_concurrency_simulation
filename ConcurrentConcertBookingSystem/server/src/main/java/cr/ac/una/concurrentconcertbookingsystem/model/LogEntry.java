package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;

/**
 * Registro individual de la bitacora.
 * Se serializa para poder enviarlo por TCP y guardarlo en JSON.
 */
public class LogEntry implements Serializable {

    private static final long serialVersionUID = 1L;

    private String date;
    private String time;
    private String action;

    public LogEntry() {
    }

    public LogEntry(String date, String time, String action) {
        this.date = date;
        this.time = time;
        this.action = action;
    }

    public String getDate() {
        return date;
    }

    public String getTime() {
        return time;
    }

    public String getAction() {
        return action;
    }
}
